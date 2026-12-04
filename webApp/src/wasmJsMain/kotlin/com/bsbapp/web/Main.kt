package com.bsbapp.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.bsbapp.web.ui.BsbWebApp
import kotlinx.browser.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val root = document.getElementById("root") ?: document.body!!
    ComposeViewport(root) {
        BsbWebApp()
    }
}
