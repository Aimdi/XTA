package com.aimdi.xtanative.ui.chrome

import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

@Composable
internal actual fun updateFile(): UpdateFile = UpdateFile.APK

@Composable
internal actual fun rememberApkInstaller(onPermission: (Boolean) -> Unit): ApkInstaller? {
    val context = LocalContext.current
    val manager = context.packageManager
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        onPermission(manager.canRequestPackageInstalls())
    }
    return remember(context, permission) {
        object : ApkInstaller {
            override suspend fun prepare(asset: ApkAsset, progress: (Float) -> Unit): File =
                asset.download(File(context.cacheDir, "updates"), { file ->
                    manager.isUpdate(context.packageName, file, asset.version)
                }, progress)

            override fun allowed() = manager.canRequestPackageInstalls()

            override fun requestPermission() {
                permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            }

            override fun install(file: File) {
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun PackageManager.isUpdate(id: String, file: File, version: String): Boolean {
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    fun PackageInfo.identity() = ApkIdentity(
        packageName,
        versionName,
        if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong(),
        (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures)?.toSet().orEmpty(),
    )
    val installed = getPackageInfo(id, flags).identity()
    val update = getPackageArchiveInfo(file.absolutePath, flags)?.identity() ?: return false
    return installed.accepts(update, version)
}
