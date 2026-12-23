SHELL := /bin/bash

# Auto-detect active LAN IP on macOS (en0/en1) or Linux, falling back to 127.0.0.1.
# Override anytime: make dev LAN_IP=192.168.1.50
LAN_IP ?= $(shell \
	ipconfig getifaddr en0 2>/dev/null || \
	ipconfig getifaddr en1 2>/dev/null || \
	hostname -I 2>/dev/null | awk '{print $$1}' || \
	echo "127.0.0.1")

SIGNALING_PORT ?= 8787
WEB_PORT ?= 4321
SIGNALING_URL ?= ws://$(LAN_IP):$(SIGNALING_PORT)/ws
WEB_URL ?= http://$(LAN_IP):$(WEB_PORT)/app

ifeq ($(shell uname -s),Darwin)
DESKTOP_STOP = pkill -f "desktopApp/build/compose/binaries/main/app/Sendrift.app/Contents/MacOS/Sendrift" 2>/dev/null || true
DESKTOP_LAUNCH = SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :desktopApp:createDistributable --no-daemon && open -W desktopApp/build/compose/binaries/main/app/Sendrift.app
else
DESKTOP_STOP = pkill -f "id\.sendrift\.com\.desktop" 2>/dev/null || true
DESKTOP_LAUNCH = SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :desktopApp:run --no-daemon
endif

define kill_port
	@PIDS="$$(lsof -ti tcp:$(1) -sTCP:LISTEN 2>/dev/null || true)"; \
	if [ -n "$$PIDS" ]; then \
		echo "Port $(1) is already in use (PID: $$(echo $$PIDS | tr '\n' ' ')). Stopping existing server..."; \
		kill $$PIDS 2>/dev/null || true; \
		sleep 1; \
		REMAINING="$$(lsof -ti tcp:$(1) -sTCP:LISTEN 2>/dev/null || true)"; \
		if [ -n "$$REMAINING" ]; then \
			kill -9 $$REMAINING 2>/dev/null || true; \
			sleep 0.5; \
		fi; \
	fi
endef

IOS_PROJECT ?= iosApp/iosApp.xcodeproj
IOS_SCHEME ?= iosApp
IOS_CONFIG ?= Debug
IOS_DERIVED_DATA ?= $(CURDIR)/build/ios-derived
IOS_SIM ?=
IOS_DEVICE ?=
IOS_TEAM_ID ?=

.PHONY: help ip stop web-signal web-app web android desktop ios ios-sim ios-device ios-list dev check hooks

help:
	@echo "Sendrift Multi-Platform Commands (LAN_IP=$(LAN_IP))"
	@echo ""
	@echo "  make ip           Show detected LAN IP and local URLs"
	@echo "  make web-signal   Run webSignaling Worker (0.0.0.0:$(SIGNALING_PORT))"
	@echo "  make web-app      Run webApp Astro server (0.0.0.0:$(WEB_PORT))"
	@echo "  make web          Run webSignaling + webApp together"
	@echo "  make android      Install & launch Android Debug APK on USB device"
	@echo "  make desktop      Run Desktop app connected to local signaling"
	@echo "  make ios          Run iOS app (physical device if connected, else Simulator)"
	@echo "  make ios-sim      Build, install & launch iOS app on Simulator (override: IOS_SIM=\"iPhone 16\")"
	@echo "  make ios-device   Build, install & launch iOS app on physical iOS device (override: IOS_DEVICE=<udid> IOS_TEAM_ID=<team>)"
	@echo "  make ios-list     List available iOS Simulators and connected physical devices"
	@echo "  make dev          Run Web (signaling + app) + Android + Desktop together"
	@echo "  make stop         Stop any running local signaling, web, or desktop dev instances"
	@echo "  make check        Run all automated checks (Bun + Gradle)"

ip:
	@echo "Detected LAN IP : $(LAN_IP)"
	@echo "Signaling URL   : $(SIGNALING_URL)"
	@echo "Web App URL     : $(WEB_URL)"

stop:
	$(call kill_port,$(SIGNALING_PORT))
	$(call kill_port,$(WEB_PORT))
	@$(DESKTOP_STOP)
	@if adb get-state >/dev/null 2>&1; then adb shell am force-stop id.sendrift.com 2>/dev/null || true; fi
	@echo "Stopped local Sendrift dev processes."

web-signal:
	$(call kill_port,$(SIGNALING_PORT))
	@echo "Starting webSignaling at ws://$(LAN_IP):$(SIGNALING_PORT)/ws ..."
	cd webSignaling && bunx wrangler dev --var LOCAL_LAN:true --ip 0.0.0.0 --port $(SIGNALING_PORT)

web-app:
	$(call kill_port,$(WEB_PORT))
	@echo "Starting webApp at $(WEB_URL) (signaling: $(SIGNALING_URL)) ..."
	cd webApp && PUBLIC_SIGNALING_URL="$(SIGNALING_URL)" bunx astro dev --host 0.0.0.0 --port $(WEB_PORT)

web:
	$(call kill_port,$(SIGNALING_PORT))
	$(call kill_port,$(WEB_PORT))
	@echo "Starting Sendrift Web stack on LAN_IP=$(LAN_IP)..."
	@echo "  Signaling : $(SIGNALING_URL)"
	@echo "  Web App   : $(WEB_URL)"
	@trap 'kill 0' INT TERM EXIT; \
	(cd webSignaling && bunx wrangler dev --var LOCAL_LAN:true --ip 0.0.0.0 --port $(SIGNALING_PORT)) & \
	(cd webApp && PUBLIC_SIGNALING_URL="$(SIGNALING_URL)" bunx astro dev --host 0.0.0.0 --port $(WEB_PORT)) & \
	wait

android:
	@echo "Installing & launching Android Debug APK with signaling=$(SIGNALING_URL) ..."
	SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :androidApp:installDebug --no-daemon
	adb shell am force-stop id.sendrift.com 2>/dev/null || true
	adb shell am start -n id.sendrift.com/.MainActivity

desktop:
	@$(DESKTOP_STOP)
	@echo "Launching Desktop app with signaling=$(SIGNALING_URL) ..."
	$(DESKTOP_LAUNCH)

ios-list:
	@echo "=== Connected Physical iOS Devices ==="
	@xcrun devicectl list devices 2>/dev/null || xcrun xctrace list devices 2>/dev/null || echo "Requires full Xcode (run: sudo xcode-select -s /Applications/Xcode.app/Contents/Developer)"
	@echo ""
	@echo "=== Available iOS Simulators ==="
	@xcrun simctl list devices available iPhone 2>/dev/null || echo "Requires full Xcode (run: sudo xcode-select -s /Applications/Xcode.app/Contents/Developer)"

ios:
	@set -euo pipefail; \
	if ! xcodebuild -version >/dev/null 2>&1; then \
		echo "Error: xcodebuild requires full Xcode. Run: sudo xcode-select -s /Applications/Xcode.app/Contents/Developer"; \
		exit 1; \
	fi; \
	DETECTED_DEVICE="$$(xcrun devicectl list devices --columns identifier,state,platform 2>/dev/null | awk 'tolower($$0) ~ /ios/ && (tolower($$0) ~ /connected/ || tolower($$0) ~ /available/) { print $$1; exit }')"; \
	if [ -n "$(IOS_DEVICE)" ] || [ -n "$$DETECTED_DEVICE" ]; then \
		$(MAKE) ios-device IOS_DEVICE="$(or $(IOS_DEVICE),$$DETECTED_DEVICE)"; \
	else \
		$(MAKE) ios-sim; \
	fi

ios-sim:
	@set -euo pipefail; \
	if ! xcodebuild -version >/dev/null 2>&1; then \
		echo "Error: xcodebuild requires full Xcode. Run: sudo xcode-select -s /Applications/Xcode.app/Contents/Developer"; \
		exit 1; \
	fi; \
	SIM_UDID="$(IOS_SIM)"; \
	if [ -n "$$SIM_UDID" ] && ! [[ "$$SIM_UDID" =~ ^[0-9A-Fa-f-]{36}$$ ]]; then \
		SIM_UDID="$$(xcrun simctl list devices available | awk -v name="$$SIM_UDID" 'index($$0, name " (") { if (match($$0, /[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}/)) { print substr($$0, RSTART, RLENGTH); exit } }')"; \
	fi; \
	if [ -z "$$SIM_UDID" ]; then \
		SIM_UDID="$$(xcrun simctl list devices booted | awk '/iPhone/ { if (match($$0, /[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}/)) { print substr($$0, RSTART, RLENGTH); exit } }')"; \
	fi; \
	if [ -z "$$SIM_UDID" ]; then \
		SIM_UDID="$$(xcrun simctl list devices available | awk '/iPhone/ { if (match($$0, /[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}/)) { print substr($$0, RSTART, RLENGTH); exit } }')"; \
	fi; \
	if [ -z "$$SIM_UDID" ]; then \
		echo "Error: No available iPhone simulator found. Run 'make ios-list' or install a Simulator runtime in Xcode."; \
		exit 1; \
	fi; \
	echo "Using iOS Simulator: $$SIM_UDID"; \
	xcrun simctl bootstatus "$$SIM_UDID" -b; \
	DEVELOPER_DIR_PATH="$$(xcode-select -p)"; \
	SIM_APP="$$DEVELOPER_DIR_PATH/Applications/Simulator.app"; \
	DEVICE_HUB="$$DEVELOPER_DIR_PATH/../Applications/DeviceHub.app"; \
	if [ -d "$$SIM_APP" ]; then \
		open "$$SIM_APP" --args -CurrentDeviceUDID "$$SIM_UDID" >/dev/null 2>&1 || true; \
	elif [ -d "$$DEVICE_HUB" ]; then \
		open "$$DEVICE_HUB" || true; \
	else \
		open -a Simulator >/dev/null 2>&1 || true; \
	fi; \
	xcodebuild \
		-project "$(IOS_PROJECT)" \
		-scheme "$(IOS_SCHEME)" \
		-configuration "$(IOS_CONFIG)" \
		-destination "id=$$SIM_UDID" \
		-derivedDataPath "$(IOS_DERIVED_DATA)" \
		SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" \
		CODE_SIGNING_ALLOWED=NO \
		build; \
	SETTINGS="$$(xcodebuild -project "$(IOS_PROJECT)" -scheme "$(IOS_SCHEME)" -configuration "$(IOS_CONFIG)" -destination "id=$$SIM_UDID" -derivedDataPath "$(IOS_DERIVED_DATA)" -showBuildSettings)"; \
	BUNDLE_ID="$$(printf '%s\n' "$$SETTINGS" | awk -F ' = ' '/^[[:space:]]*PRODUCT_BUNDLE_IDENTIFIER = / { print $$2; exit }')"; \
	BUILD_DIR="$$(printf '%s\n' "$$SETTINGS" | awk -F ' = ' '/^[[:space:]]*TARGET_BUILD_DIR = / { print $$2; exit }')"; \
	WRAPPER="$$(printf '%s\n' "$$SETTINGS" | awk -F ' = ' '/^[[:space:]]*WRAPPER_NAME = / { print $$2; exit }')"; \
	APP_PATH="$$BUILD_DIR/$$WRAPPER"; \
	echo "Installing $$APP_PATH ($$BUNDLE_ID) ..."; \
	xcrun simctl terminate "$$SIM_UDID" "$$BUNDLE_ID" 2>/dev/null || true; \
	xcrun simctl install "$$SIM_UDID" "$$APP_PATH"; \
	echo "Launching $$BUNDLE_ID on Simulator ..."; \
	xcrun simctl launch "$$SIM_UDID" "$$BUNDLE_ID"

ios-device:
	@set -euo pipefail; \
	if ! xcodebuild -version >/dev/null 2>&1; then \
		echo "Error: xcodebuild requires full Xcode. Run: sudo xcode-select -s /Applications/Xcode.app/Contents/Developer"; \
		exit 1; \
	fi; \
	DEVICE_ID="$(IOS_DEVICE)"; \
	if [ -z "$$DEVICE_ID" ]; then \
		DEVICE_ID="$$(xcrun devicectl list devices --columns identifier,state,platform 2>/dev/null | awk 'tolower($$0) ~ /ios/ && (tolower($$0) ~ /connected/ || tolower($$0) ~ /available/) { print $$1; exit }')"; \
	fi; \
	if [ -z "$$DEVICE_ID" ]; then \
		echo "Error: No connected physical iOS device found. Connect your iPhone/iPad, unlock it, and run 'make ios-list'."; \
		exit 1; \
	fi; \
	echo "Using physical iOS device: $$DEVICE_ID"; \
	TEAM_ARGS=(); \
	if [ -n "$(IOS_TEAM_ID)" ]; then \
		TEAM_ARGS=(DEVELOPMENT_TEAM="$(IOS_TEAM_ID)"); \
	fi; \
	xcodebuild \
		-project "$(IOS_PROJECT)" \
		-scheme "$(IOS_SCHEME)" \
		-configuration "$(IOS_CONFIG)" \
		-destination "id=$$DEVICE_ID" \
		-derivedDataPath "$(IOS_DERIVED_DATA)" \
		SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" \
		-allowProvisioningUpdates \
		$${TEAM_ARGS[@]+"$${TEAM_ARGS[@]}"} \
		build; \
	SETTINGS="$$(xcodebuild -project "$(IOS_PROJECT)" -scheme "$(IOS_SCHEME)" -configuration "$(IOS_CONFIG)" -destination "id=$$DEVICE_ID" -derivedDataPath "$(IOS_DERIVED_DATA)" $${TEAM_ARGS[@]+"$${TEAM_ARGS[@]}"} -showBuildSettings)"; \
	BUNDLE_ID="$$(printf '%s\n' "$$SETTINGS" | awk -F ' = ' '/^[[:space:]]*PRODUCT_BUNDLE_IDENTIFIER = / { print $$2; exit }')"; \
	BUILD_DIR="$$(printf '%s\n' "$$SETTINGS" | awk -F ' = ' '/^[[:space:]]*TARGET_BUILD_DIR = / { print $$2; exit }')"; \
	WRAPPER="$$(printf '%s\n' "$$SETTINGS" | awk -F ' = ' '/^[[:space:]]*WRAPPER_NAME = / { print $$2; exit }')"; \
	APP_PATH="$$BUILD_DIR/$$WRAPPER"; \
	echo "Installing $$APP_PATH ($$BUNDLE_ID) on device ..."; \
	xcrun devicectl device install app --device "$$DEVICE_ID" "$$APP_PATH"; \
	echo "Launching $$BUNDLE_ID on device ..."; \
	xcrun devicectl device process launch --device "$$DEVICE_ID" "$$BUNDLE_ID"

dev:
	$(call kill_port,$(SIGNALING_PORT))
	$(call kill_port,$(WEB_PORT))
	@$(DESKTOP_STOP)
	@echo "Starting full Sendrift local stack on LAN_IP=$(LAN_IP)..."
	@echo "  Signaling : $(SIGNALING_URL)"
	@echo "  Web App   : $(WEB_URL)"
	@trap 'kill 0' INT TERM EXIT; \
	(cd webSignaling && bunx wrangler dev --var LOCAL_LAN:true --ip 0.0.0.0 --port $(SIGNALING_PORT)) & \
	(cd webApp && PUBLIC_SIGNALING_URL="$(SIGNALING_URL)" bunx astro dev --host 0.0.0.0 --port $(WEB_PORT)) & \
	sleep 2; \
	if adb get-state >/dev/null 2>&1; then \
		SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :androidApp:installDebug --no-daemon && \
		adb shell am force-stop id.sendrift.com 2>/dev/null || true && \
		adb shell am start -n id.sendrift.com/.MainActivity; \
	else \
		echo "No USB Android device detected via adb; skipping Android install."; \
	fi; \
	( $(DESKTOP_LAUNCH) ) & \
	wait

check:
	cd webSignaling && bun run typecheck && bun run test && HOME=/tmp bunx wrangler deploy --env="" --dry-run --outdir dist
	cd webApp && ASTRO_TELEMETRY_DISABLED=1 bun run typecheck && bun run test && ASTRO_TELEMETRY_DISABLED=1 bun run build && bun run verify:seo
	./gradlew ktlintCheck :shared:testAndroidHostTest :shared:jvmTest :composeApp:jvmTest :androidApp:lintDebug :androidApp:assembleDebug :desktopApp:compileKotlinJvm --no-daemon

hooks:
	git config core.hooksPath .githooks
	@echo "Git hooks enabled from .githooks/"
