cask "sendrift-app" do
  arch arm: "arm64"
  version "1.2.2"
  sha256 "6731f1fefad32e0e4d4592a4a2ef2b116b1891d3bf6f06c4427e0cffd718361d"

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
