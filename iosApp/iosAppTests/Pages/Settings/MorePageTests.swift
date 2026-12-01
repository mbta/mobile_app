//
//  MorePageTests.swift
//  iosAppTests
//
//  Created by Horn, Melody on 2024-05-03.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Combine
@testable import iosApp
import Shared
import ViewInspector
import XCTest

final class MorePageTests: XCTestCase {
    @MainActor func testLoadsState() async throws {
        let sut = MorePage(highlight: nil)
        let exp = sut.inspection.inspect(after: 1) { view in
            XCTAssertTrue(try view.find(text: "Debug Mode").parent().parent().find(ViewType.Toggle.self).isOn())
            XCTAssertTrue(try view.find(text: "Map Display").parent().parent().find(ViewType.Toggle.self).isOn())
        }

        try await ViewHosting.host(
            sut.withFixedSettings([
                .devDebugMode: true,
                .searchRouteResults: false,
                .hideMaps: false
            ])
        ) {
            await fulfillment(of: [exp], timeout: 2)
        }
    }

    @MainActor func testSavesState() async throws {
        let savedExp = expectation(description: "saved state")

        let settingsRepository = MockSettingsRepository(
            onSaveSettings: {
                let devDebugModeSetting = $0[.devDebugMode] ?? false
                XCTAssertTrue(devDebugModeSetting.boolValue)
                savedExp.fulfill()
            }
        )

        let sut = MorePage(highlight: nil)
        let tapExp = sut.inspection.inspect(after: 1) { view in
            try view.find(text: "Debug Mode").parent().parent().find(ViewType.Toggle.self).tap()
        }

        try await ViewHosting.host(sut.environmentObject(SettingsCache(settingsRepo: settingsRepository))) {
            await fulfillment(of: [tapExp, savedExp], timeout: 5)
        }
    }

    @MainActor func testAccessibilityToggleUpdatesSubscriptions() async throws {
        let savedExp = expectation(description: "saved state")
        let updateExp = expectation(description: "updated subscription accessibility")

        let settingsRepository = MockSettingsRepository(
            onSaveSettings: {
                let accessibilitySetting = $0[.stationAccessibility] ?? false
                XCTAssertTrue(accessibilitySetting.boolValue)
                savedExp.fulfill()
            }
        )

        let expectedInstallationId = "fcm_installation_id"
        FcmInstallationIdContainer.shared.installationId = expectedInstallationId
        let mockRepos = MockRepositories()
        mockRepos.subscriptions = MockSubscriptionsRepository(
            onUpdateSubscriptions: { _, _, _ in },
            onUpdateAccessibility: { installationId, accessibility, locale in
                XCTAssertEqual(expectedInstallationId, installationId)
                XCTAssertTrue(accessibility.boolValue)
                XCTAssertEqual("en", locale)
                updateExp.fulfill()
            },
            onUpdateParking: { _, _, _ in }
        )
        loadKoinMocks(repositories: mockRepos)

        let sut = MorePage(highlight: nil)
        let tapExp = sut.inspection.inspect(after: 1) { view in
            try view.find(text: "Station Accessibility Info").parent().parent().find(ViewType.Toggle.self).tap()
        }

        try await ViewHosting.host(sut.environmentObject(
            SettingsCache(settingsRepo: settingsRepository, cache: [:])
        )) {
            await fulfillment(of: [tapExp, savedExp, updateExp], timeout: 5)
        }
    }

    @MainActor func testLinksExist() async throws {
        let sut = MorePage(highlight: nil)
        let exp = sut.inspection.inspect(after: 0) { view in
            try XCTAssertNotNil(view.find(text: "Send App Feedback"))
            try XCTAssertNotNil(view.find(text: "Trip Planner"))
            try XCTAssertNotNil(view.find(text: "Fare Information"))
            try XCTAssertNotNil(view.find(text: "Commuter Rail and Ferry Tickets"))
            try XCTAssertNotNil(view.find(text: "Terms of Use"))
            try XCTAssertNotNil(view.find(text: "Privacy Policy"))
            try XCTAssertNotNil(view.find(text: "View Source on GitHub"))
            try XCTAssertNotNil(view.find(text: "617-222-3200"))
        }

        try await ViewHosting.host(sut.withFixedSettings([:])) {
            await fulfillment(of: [exp], timeout: 3)
        }
    }

    @MainActor func testShowsBuildNumberOnTap() {
        let sut = MorePage(highlight: nil)

        let infoPlist = Bundle.main.infoDictionary
        guard let version = infoPlist?["CFBundleShortVersionString"] as? String,
              let build = infoPlist?["CFBundleVersion"] as? String
        else {
            XCTFail("version info not found")
            return
        }
        let versionText = "version \(version)"
        let versionAndBuildText = "\(versionText) (\(build))"

        let exp = sut.inspection.inspect { view in
            XCTAssertThrowsError(try view.find(text: versionAndBuildText))
            try view.find(text: versionText).callOnTapGesture()
            XCTAssertNotNil(try view.find(text: versionAndBuildText))
        }

        ViewHosting.host(view: sut.withFixedSettings([:]))
        defer { ViewHosting.expel() }

        wait(for: [exp], timeout: 1)
    }
}
