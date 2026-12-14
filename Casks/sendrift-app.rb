cask "sendrift-app" do
  arch arm: "arm64"
  version "1.1.4"
  sha256 "ebdc5f6b1c9216b68f88be6bff706fd8a1a3521e655b4b4da25ef04bf4cf6212"

  url "https://github.com/Udean777/Sendrift/releases/download/v#{version}/Sendrift-v#{version}-macOS-#{arch}.dmg"
  name "Sendrift"
  desc "Cross-platform peer-to-peer local network file transfer app"
  homepage "https://github.com/Udean777/Sendrift"

  depends_on arch: :arm64
  depends_on macos: ">= :ventura"

  app "Sendrift.app"

  postflight do
    system_command "/usr/bin/xattr",
                   args: ["-cr", "#{appdir}/Sendrift.app"],
                   sudo: false
  end

  zap trash: [
    "~/Library/Application Support/Sendrift",
    "~/Library/Preferences/id.sendrift.com.desktop.plist",
  ]
end
