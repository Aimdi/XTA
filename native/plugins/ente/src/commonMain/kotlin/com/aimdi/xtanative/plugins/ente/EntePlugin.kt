package com.aimdi.xtanative.plugins.ente

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.aimdi.xtanative.ui.plugins.PluginBody
import com.aimdi.xtanative.ui.plugins.PluginFiledPost
import com.aimdi.xtanative.ui.plugins.PluginFolderOption
import com.aimdi.xtanative.ui.plugins.PluginFootprint
import com.aimdi.xtanative.ui.plugins.PluginHost
import com.aimdi.xtanative.ui.plugins.PluginPostAction
import com.aimdi.xtanative.ui.plugins.PluginSharedPost
import com.aimdi.xtanative.ui.plugins.XtaPlugin

/**
 * Ente Photos as a downloadable plugin: no tab of its own, but "Upload media
 * to Ente" in Saved's folder dialog and "Upload to Ente" in post sheets with
 * media, sending photos and videos through the reader's own MCP_Ente bridge
 * into their self-hosted, end-to-end encrypted Ente Photos instance. That
 * upload to the reader's own server is the only write it makes; nothing
 * reaches the network a post came from.
 */
class EntePlugin : XtaPlugin() {
    private var attached: EnteApp? = null
    private val app: EnteApp get() = checkNotNull(attached) { "Ente was asked for something before it was attached" }

    override val id: String = "ente"
    override val brandColor: Color = Color(0xFF1DB954)
    override val icon: ImageVector get() = EnteIcons.Mark
    override val category: Category = Category.MEDIA

    override fun title(language: String): String = Strings.plugin_name.get(language)

    override fun description(language: String): String = Strings.plugin_description.get(language)

    override fun attach(host: PluginHost) {
        attached = EnteApp(host)
    }

    override fun detach() {
        attached = null
    }

    override val settings: PluginBody = { frame -> EnteSettingsBody(app, frame) }

    override val folderOption: PluginFolderOption = PluginFolderOption(
        title = { language -> Strings.auto_upload.get(language) },
        description = { language -> Strings.auto_upload_description.get(language) },
    )

    override suspend fun filed(post: PluginFiledPost) = app.filed(post)

    override fun postSheetActions(post: PluginSharedPost): List<PluginPostAction> {
        if (post.media.isEmpty()) return emptyList()
        val running = app
        return listOf(
            PluginPostAction(EnteIcons.Mark, { language -> Strings.upload_action.get(language) }) { shared ->
                running.uploadPost(shared)
            },
        )
    }

    /** The files sent to the reader's Ente Photos bridge from this device, kept in the upload log. */
    override suspend fun footprint(): PluginFootprint = PluginFootprint(app.log.count())
}
