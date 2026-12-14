cask "sendrift-app" do
  arch arm: "arm64"
  version "1.1.3"
  sha256 "0d3f11a9dc8cea91d8fd1a61865a77d772f7294de42bdcc2d040f871e9714194"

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
