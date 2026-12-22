//
//  MorePage.swift
//  iosApp
//
//  Created by Horn, Melody on 2024-04-30.
//  Copyright © 2024 MBTA. All rights reserved.
//

import Shared
import SwiftUI

struct MorePage: View {
    @ObserveInjection var inject
    let inspection = Inspection<Self>()

    let highlight: MoreSection.Category?

    let viewModel = ViewModelDI().more
    @State var showingBuildNumber = false
    @State private var path = NavigationPath()

    @ObservedObject var fcmInstallationIdContainer = FcmInstallationIdContainer.shared
    @EnvironmentObject var settingsCache: SettingsCache

    private let translation = NSLocalizedString("key/current_locale", comment: "")

    var infoPlist: [String: Any]? { Bundle.main.infoDictionary }
    var version: String? { infoPlist?["CFBundleShortVersionString"] as? String }

    init(highlight: MoreSection.Category?) {
        self.highlight = highlight
    }

    var sections: [MoreSection] {
        viewModel.getSections(
            translation: translation,
            version: version,
            settings: settingsCache.cache?.mapValues { KotlinBoolean(bool: $0) } ?? [:],
            licensesCallback: {
                path.append(MoreNavTarget.licenses)
            }
        )
    }

    var body: some View {
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                HStack(alignment: .bottom) {
                    Text("MBTA Go")
                        .font(Typography.title1Bold)
                        .accessibilityAddTraits(.isHeader)
                        .accessibilityHeading(.h1)
                    Spacer()
                    let build = infoPlist?["CFBundleVersion"] as? String ?? "?"
                    if let version {
                        if showingBuildNumber {
                            Text(
                                "version \(version) (\(build))",
                                comment: "Version number and more detailed build number label on the More page"
                            )
                            .font(Typography.footnote)
                        } else {
                            Text(
                                "version \(version)",
                                comment: "Version number label on the More page"
                            )
                            .font(Typography.footnote)
                            .onTapGesture {
                                showingBuildNumber = true
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(Color.fill3)
                HaloSeparator(height: 2)

                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        ForEach(sections, id: \.id) { section in
                            MoreSectionView(
                                section: section,
                                highlight: section.id == highlight,
                                onChangeSetting: { setting, newValue in
                                    switch setting {
                                    case .stationAccessibility:
                                        if let fcmInstallationId = fcmInstallationIdContainer.installationId {
                                            viewModel.updateAccessibility(
                                                fcmInstallationId: fcmInstallationId,
                                                includeAccessibility: newValue,
                                                locale: NSLocalizedString("key/current_locale", comment: "")
                                            )
                                        }
                                    case .parkingAlerts:
                                        if let fcmInstallationId = fcmInstallationIdContainer.installationId {
                                            viewModel.updateParking(
                                                fcmInstallationId: fcmInstallationId,
                                                includeParking: newValue,
                                                locale: NSLocalizedString("key/current_locale", comment: "")
                                            )
                                        }
                                    case .devDebugMode, .hideMaps, .searchRouteResults, .timeOrderedDepartures,
                                         .inSeatTransfers:
                                        break
                                    }
                                }
                            )
                        }
                        HStack(alignment: .center, spacing: 16) {
                            Image(.mbtaLogo)
                                .resizable()
                                .frame(width: 64, height: 64)
                                .accessibilityLabel(Text("MBTA Logo", comment: "Accessibility text for logo"))
                            Text("Made with ♥ by the T")
                                .font(Typography.callout)
                                .accessibilityLabel(Text("Made with love, by the T"))
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 24)
                    .navigationDestination(for: MoreNavTarget.self) {
                        switch $0 {
                        case .licenses:
                            List(Dependency.companion.getAllDependencies(), id: \.id) { dependency in
                                NavigationLink(
                                    value: MoreNavTarget.dependency(dependency),
                                    label: { Text(dependency.name) }
                                )
                            }
                            .padding(.top, -11)
                            .background(Color.fill1)
                            .scrollContentBackground(.hidden)
                            .navigationTitle("Software Licenses")
                            .toolbarBackground(Color.fill2, for: .navigationBar)
                            .toolbarBackground(.visible, for: .navigationBar)
                        case let .dependency(dependency):
                            ScrollView {
                                VStack(alignment: .leading, spacing: 24) {
                                    Text(dependency.name)
                                        .font(Typography.title2Bold)
                                        .multilineTextAlignment(.leading)
                                    Text(dependency.licenseText)
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 24)
                            }
                            .background(Color.fill1)
                            .foregroundStyle(Color.text)
                            .toolbarBackground(Color.fill2, for: .navigationBar)
                            .toolbarBackground(.visible, for: .navigationBar)
                        }
                    }
                }
                .background(Color.fill1)
            }
            .background(Color.fill1)
        }
        .onReceive(inspection.notice) { inspection.visit(self, $0) }
        .enableInjection()
    }
}

#Preview {
    MorePage(highlight: nil)
        .font(Typography.body)
        .withFixedSettings([:])
}
