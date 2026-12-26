cask "sendrift-app" do
  arch arm: "arm64"
  version "1.2.1"
  sha256 "9f49c2a12d12785e00378be3f9d05729df5c95b74b63081e21422924fa212b74"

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
