package io.github.benjaamonti.dibs.ui

import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.benjaamonti.dibs.R
import io.github.benjaamonti.dibs.data.ServerStatus

/** What a server status says and in which alert colours: the one place to touch when adding a status. */
private class StatusLook(val title: String, val body: String?, val colors: AlertColors)

@Composable
private fun lookOf(status: ServerStatus): StatusLook {
    val c = LocalDibsColors.current
    return when (status) {
        ServerStatus.ONLINE -> StatusLook(stringResource(R.string.status_online), stringResource(R.string.status_online_body), c.ok)
        ServerStatus.OFFLINE -> StatusLook(
            stringResource(R.string.status_offline), stringResource(R.string.status_offline_body), c.warning,
        )
        ServerStatus.UNAUTHORIZED -> StatusLook(
            stringResource(R.string.status_unauthorized), stringResource(R.string.status_unauthorized_body), c.error,
        )
        ServerStatus.CHECKING -> StatusLook(stringResource(R.string.status_checking), null, c.info)
        ServerStatus.NOT_CONFIGURED -> StatusLook(stringResource(R.string.status_not_configured), stringResource(R.string.status_not_configured_body), c.info)
    }
}

/** The server alert, shown only in Ajustes (user's call), with a check-again action. */
@Composable
fun ServerStatusAlert(status: ServerStatus, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val look = lookOf(status)
    SeerrAlert(look.colors, look.title, modifier, look.body) {
        IconButton(onClick = onRefresh) { HeroIcon(R.drawable.hi_arrow_path, contentDescription = stringResource(R.string.check_again)) }
    }
}
