//
//  ProductionAppView.swift
//  iosApp
//
//  Created by Brady, Kayla on 4/24/24.
//  Copyright © 2024 MBTA. All rights reserved.
//

import os
import Shared
import SwiftPhoenixClient
import SwiftUI

#if LOCAL
    let appVariant = AppVariant.local
#elseif DEVORANGE
    let appVariant = AppVariant.devOrange
#elseif STAGING
    let appVariant = AppVariant.staging
#elseif PROD
    let appVariant = AppVariant.prod
#endif

struct ProductionAppView: View {
    @ObserveInjection var inject
    @StateObject var locationDataManager: LocationDataManager
    @StateObject var contentVM: ContentViewModel = .init()
    @StateObject var socketProvider: SocketProvider
    @StateObject var viewportProvider: ViewportProvider
    private static let errorDataKey = ErrorKey(sheets: [], id: "socket")

    init() {
        Self.initSentry()
        if CommandLine.arguments.contains("--default-mocks") {
            HelpersKt.startKoinIOSTestApp()
            self.init(socket: MockSocket())
        } else if CommandLine.arguments.contains("--e2e-mocks") {
            var settings: [Settings: KotlinBoolean] = [:]
            if CommandLine.arguments.contains("--skip-map") {
                settings[Settings.hideMaps] = KotlinBoolean(bool: true)
            }

            var favorites = Favorites(routeStopDirection: [:])
            if CommandLine.arguments.contains("--mock-favorites") {
                favorites = Favorites(routeStopDirection: [.init(route: Route.Id("Red"),
                                                                 stop: "place-davis",
                                                                 direction: 0): .init(notifications: .init(
                        enabled: true,
                        windows: [FavoriteSettings.NotificationsWindow(
                            startTime: .init(
                                hour: 1,
                                minute: 0,
                                second: 0,
                                nanosecond: 0
                            ),
                            endTime: .init(
                                hour: 2,
                                minute: 0,
                                second: 0,
                                nanosecond: 0
                            ),
                            daysOfWeek: [.thursday]
                        )]
                    ))])
            }

            HelpersKt.startKoinE2E(settings: settings, favorites: favorites)
            self.init(socket: MockSocket())
        } else {
            let socket = Self.initSocket()
            Self.initKoin(socket: socket)
            self.init(socket: socket)
        }
    }

    init(socket: PhoenixSocket) {
        // Can only add error handling once koin is initialized
        var errorBannerRepository: IErrorBannerStateRepository = RepositoryDI().errorBanner
        var debugRepository: IDebugRepository = RepositoryDI().debug
        Self.addSocketErrorHandling(
            socket: socket,
            errorBannerRepository: errorBannerRepository,
            debugRepository: debugRepository
        )
        // ignore updates less than 10m
        _locationDataManager = StateObject(wrappedValue: LocationDataManager(distanceFilter: 10))
        _socketProvider = StateObject(wrappedValue: SocketProvider(socket: socket))
        _viewportProvider = StateObject(wrappedValue: ViewportProvider())
    }

    var body: some View {
        SettingsCacheProvider {
            ContentView(contentVM: contentVM)
                .font(Typography.body)
                .environmentObject(locationDataManager)
                .environmentObject(socketProvider)
                .environmentObject(viewportProvider)
        }
        .enableInjection()
    }

    private static func addSocketErrorHandling(
        socket: PhoenixSocket,
        errorBannerRepository: IErrorBannerStateRepository,
        debugRepository: IDebugRepository
    ) {
        socket.onError { error, response in
            Task {
                try await debugRepository.setSocketConnected(isConnected: false)
                try await errorBannerRepository.setDataError(
                    key: errorDataKey,
                    details: "\(error) \(response)",
                    action: {
                        socket.attach()
                    }
                )
            }
            Logger().debug("socket error: \(error) \(response)")
            Sentry.shared.addBreadcrumb(breadcrumb: .init(level: .info,
                                                          type: nil,
                                                          message: "socket error",
                                                          category: "socket",
                                                          data: ["error": error, "response": response]))
        }
        socket.onAttach {
            Task {
                try await errorBannerRepository.clearDataError(key: errorDataKey)
                try await debugRepository.setSocketConnected(isConnected: true)
            }
        }
        socket.onDetach {
            Task {
                try await debugRepository.setSocketConnected(isConnected: false)
            }
        }
    }

    private static func initSocket() -> PhoenixSocket {
        let locale = NSLocalizedString("key/current_locale", comment: "")
        let socket = Socket(appVariant.socketUrl, paramsClosure: { ["locale": locale] })

        // decreasing default from 5s
        socket.reconnectAfter = { tries in
            tries > 9 ? 2.0 : [0.01, 0.05, 0.1, 0.15, 0.2, 0.25, 0.5, 1.0, 2.0][tries - 1]
        }

        // decreasing default from 10s
        socket.rejoinAfter = { tries in
            tries > 2 ? 2 : [1, 2][tries - 1]
        }

        socket.timeout = 3.0

        socket.withRawMessages()
        socket.onOpen {
            Logger().debug("Socket opened")

            Sentry.shared.addBreadcrumb(breadcrumb: .init(level: .info,
                                                          type: nil,
                                                          message: "socket opened",
                                                          category: "socket",
                                                          data: nil))
        }
        socket.onClose {
            Logger().debug("Socket closed")
            Sentry.shared.addBreadcrumb(breadcrumb: .init(level: .info,
                                                          type: nil,
                                                          message: "socket closed",
                                                          category: "socket",
                                                          data: nil))
        }
        return socket
    }

    private static func initKoin(socket: PhoenixSocket) {
        let nativeModule: Koin_coreModule = MakeNativeModuleKt.makeNativeModule(
            accessibilityStatus: AccessibilityStatusRepository(),
            analytics: AnalyticsProvider.shared,
            currentAppVersion: CurrentAppVersionRepository(),
            networkConnectivityMonitor: NetworkConnectivityMonitor(),
            socket: socket,
        )
        HelpersKt.doInitKoin(appVariant: appVariant, nativeModule: nativeModule)
    }

    private static func initSentry() {
        if let sentryDsn = Bundle.main.object(forInfoDictionaryKey: "SENTRY_DSN_IOS") as? String {
            let sentryEnv = Bundle.main.object(forInfoDictionaryKey: "SENTRY_ENVIRONMENT") as? String ?? "debug"
            let versionName = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
            let versionCode = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? ""
            AppSetupKt.initializeSentry(
                dsn: sentryDsn,
                environment: sentryEnv,
                versionName: versionName,
                versionCode: versionCode
            )
        } else {
            Logger().warning("skipping sentry initialization - SENTRY_DSN_IOS not configured")
        }
    }
}
