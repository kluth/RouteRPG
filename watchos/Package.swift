// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "KiloQuestPausePlan",
    products: [.library(name: "PausePlan", targets: ["PausePlan"])],
    targets: [
        .target(name: "PausePlan", path: ".", exclude: [
            "Info.plist", "KiloQuestWatch.swift", "PulseReader.swift", "PausePlanTests.swift",
            "README.md", "Watch.entitlements", "project.yml"
        ], sources: ["PausePlan.swift"]),
        .testTarget(name: "PausePlanTests", dependencies: ["PausePlan"], path: ".", exclude: [
            "Info.plist", "KiloQuestWatch.swift", "PulseReader.swift", "PausePlan.swift",
            "README.md", "Watch.entitlements", "project.yml"
        ], sources: ["PausePlanTests.swift"])
    ]
)
