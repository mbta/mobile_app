package com.mbta.tid.mbta_app

import com.mbta.tid.mbta_app.utils.getSentryBeforeSend
import io.sentry.kotlin.multiplatform.Sentry
import io.sentry.kotlin.multiplatform.SentryOptions

public fun initializeSentry(
    dsn: String,
    environment: String,
    versionName: String,
    versionCode: String,
) {
    val beforeSend = getSentryBeforeSend()
    val configuration: (SentryOptions) -> Unit = {
        it.dsn = dsn
        it.environment = environment
        it.release = "$versionName ($versionCode)"
        it.beforeBreadcrumb = { breadcrumb -> breadcrumb }
        it.beforeSend = beforeSend::processEvent
        it.enableUnhandledCppExceptionMonitoring = false
    }
    Sentry.init(configuration)
}
