package com.gokhanrgn.yedekleme.drive

import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Yalnızca bu uygulamanın oluşturduğu Drive dosyalarına erişen drive.file izni. */
object DriveAuth {
    private const val SCOPE = "https://www.googleapis.com/auth/drive.file"

    suspend fun authorize(context: Context): AuthorizationResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE)))
            .build()
        return Identity.getAuthorizationClient(context).authorize(request).await()
    }

    /** Arka planda sessizce jeton alır; kullanıcı onayı gerekiyorsa hata verir. */
    suspend fun token(context: Context): String {
        val result = authorize(context)
        if (result.hasResolution()) error("Google Drive bağlantısı gerekli. Uygulamayı açıp yeniden bağlanın.")
        return result.accessToken ?: error("Drive erişim jetonu alınamadı.")
    }

    suspend fun invalidate(context: Context, token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
        Unit
    }
}
