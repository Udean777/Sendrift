cask "sendrift-app" do
  arch arm: "arm64"
  version "1.0.0"
  sha256 "9ac1bb29582f1a17f8e2f1398fafae5ebb63c0341e8af84bc78924513e195ca8"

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
