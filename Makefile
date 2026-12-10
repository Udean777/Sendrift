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

.PHONY: help ip web-signal web-app web android desktop dev check

help:
	@echo "Sendrift Multi-Platform Commands (LAN_IP=$(LAN_IP))"
	@echo ""
	@echo "  make ip           Show detected LAN IP and local URLs"
	@echo "  make web-signal   Run webSignaling Worker (0.0.0.0:$(SIGNALING_PORT))"
	@echo "  make web-app      Run webApp Astro server (0.0.0.0:$(WEB_PORT))"
	@echo "  make web          Run webSignaling + webApp together"
	@echo "  make android      Install & launch Android Debug APK on USB device"
	@echo "  make desktop      Run Desktop app connected to local signaling"
	@echo "  make dev          Run Web (signaling + app) + Android + Desktop together"
	@echo "  make check        Run all automated checks (Bun + Gradle)"

ip:
	@echo "Detected LAN IP : $(LAN_IP)"
	@echo "Signaling URL   : $(SIGNALING_URL)"
	@echo "Web App URL     : $(WEB_URL)"

web-signal:
	@echo "Starting webSignaling at ws://$(LAN_IP):$(SIGNALING_PORT)/ws ..."
	cd webSignaling && bunx wrangler dev --ip 0.0.0.0 --port $(SIGNALING_PORT)

web-app:
	@echo "Starting webApp at $(WEB_URL) (signaling: $(SIGNALING_URL)) ..."
	cd webApp && PUBLIC_SIGNALING_URL="$(SIGNALING_URL)" bunx astro dev --host 0.0.0.0 --port $(WEB_PORT)

web:
	@echo "Starting Sendrift Web stack on LAN_IP=$(LAN_IP)..."
	@echo "  Signaling : $(SIGNALING_URL)"
	@echo "  Web App   : $(WEB_URL)"
	@trap 'kill 0' INT TERM EXIT; \
	(cd webSignaling && bunx wrangler dev --ip 0.0.0.0 --port $(SIGNALING_PORT)) & \
	(cd webApp && PUBLIC_SIGNALING_URL="$(SIGNALING_URL)" bunx astro dev --host 0.0.0.0 --port $(WEB_PORT)) & \
	wait

android:
	@echo "Installing & launching Android Debug APK with signaling=$(SIGNALING_URL) ..."
	SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :androidApp:installDebug --no-daemon
	adb shell am start -n id.sendrift.com/.MainActivity

desktop:
	@echo "Launching Desktop app with signaling=$(SIGNALING_URL) ..."
	SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :desktopApp:run --no-daemon

dev:
	@echo "Starting full Sendrift local stack on LAN_IP=$(LAN_IP)..."
	@echo "  Signaling : $(SIGNALING_URL)"
	@echo "  Web App   : $(WEB_URL)"
	@trap 'kill 0' INT TERM EXIT; \
	(cd webSignaling && bunx wrangler dev --ip 0.0.0.0 --port $(SIGNALING_PORT)) & \
	(cd webApp && PUBLIC_SIGNALING_URL="$(SIGNALING_URL)" bunx astro dev --host 0.0.0.0 --port $(WEB_PORT)) & \
	sleep 2; \
	if adb get-state >/dev/null 2>&1; then \
		SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :androidApp:installDebug --no-daemon && \
		adb shell am start -n id.sendrift.com/.MainActivity; \
	else \
		echo "No USB Android device detected via adb; skipping Android install."; \
	fi; \
	SENDRIFT_SIGNALING_URL="$(SIGNALING_URL)" ./gradlew :desktopApp:run --no-daemon & \
	wait

check:
	cd webSignaling && bun run typecheck && bun run test && HOME=/tmp bunx wrangler deploy --dry-run --outdir dist
	cd webApp && ASTRO_TELEMETRY_DISABLED=1 bun run typecheck && bun run test && ASTRO_TELEMETRY_DISABLED=1 bun run build && bun run verify:seo
	./gradlew ktlintCheck :shared:testAndroidHostTest :shared:jvmTest :androidApp:lintDebug :androidApp:assembleDebug :desktopApp:compileKotlinJvm --no-daemon
