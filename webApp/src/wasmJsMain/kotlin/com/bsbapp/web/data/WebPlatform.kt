@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bsbapp.web.data

fun currentTimeMillis(): Long = jsDateNow().toLong()

private fun jsDateNow(): Double = js("Date.now()")

fun copyTextToClipboard(text: String) {
    jsCopyToClipboard(text)
}

private fun jsCopyToClipboard(text: String): Unit = js(
    """
    {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(text).catch(function() {});
        }
    }
    """
)

fun downloadTextFile(filename: String, mimeType: String, content: String) {
    jsDownloadTextFile(filename, mimeType, content)
}

private fun jsDownloadTextFile(filename: String, mimeType: String, content: String): Unit = js(
    """
    {
        var blob = new Blob([content], { type: mimeType });
        var url = URL.createObjectURL(blob);
        var a = document.createElement('a');
        a.href = url;
        a.download = filename;
        document.body.appendChild(a);
        a.click();
        document.body.removeChild(a);
        setTimeout(function() { URL.revokeObjectURL(url); }, 1000);
    }
    """
)
