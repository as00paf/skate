package com.pafoid.skate.editor.assetstore.providers

import com.pafoid.skate.editor.assetstore.HttpResult
import com.pafoid.skate.editor.assetstore.StoreHttp
import com.pafoid.skate.editor.assetstore.StoreHttpException

internal fun StoreHttp.getOk(url: String, httpError: (HttpResult) -> String): HttpResult {
    val result = get(url)
    if (!result.isSuccess) throw StoreHttpException(result.status, httpError(result))
    return result
}
