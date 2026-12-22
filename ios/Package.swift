// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "Telefam",
    platforms: [
        .iOS(.v16)
    ],
    products: [
        .library(name: "TelefamCore", targets: ["Telefam"])
    ],
    targets: [
        .target(
            name: "Telefam",
            path: "Telefam",
            exclude: ["Info.plist", "Telefam.entitlements", "Assets.xcassets", "Inter.ttf"]
        )
    ]
)
