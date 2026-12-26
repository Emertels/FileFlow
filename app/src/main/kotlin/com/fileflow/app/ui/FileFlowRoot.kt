package com.fileflow.app.ui

import androidx.compose.runtime.Composable

/**
 * Raiz do app: escolhe a interface conforme o aparelho.
 * Mesma lógica, duas apresentações — celular (toque) e TV (controle remoto).
 */
@Composable
fun FileFlowRoot(isTv: Boolean, vm: AppViewModel) {
    if (isTv) {
        com.fileflow.app.ui.tv.TvApp(vm)
    } else {
        com.fileflow.app.ui.mobile.MobileApp(vm)
    }
}
