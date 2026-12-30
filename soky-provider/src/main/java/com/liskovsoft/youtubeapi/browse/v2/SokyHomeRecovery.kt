package com.liskovsoft.youtubeapi.browse.v2

import com.liskovsoft.googlecommon.common.helpers.RetrofitHelper
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.youtubeapi.browse.v2.gen.*
import com.liskovsoft.youtubeapi.common.helpers.PostDataHelper
import com.liskovsoft.youtubeapi.common.models.impl.mediagroup.*

/** Independent WEB Home fallback, using the upstream WEB renderer and normal auth handling. */
object SokyHomeRecovery {
    private val api by lazy { RetrofitHelper.create(BrowseApi::class.java) }

    @JvmStatic
    fun getHome(authenticated: Boolean): List<MediaGroup> {
        val query = PostDataHelper.createQueryWeb("\"browseId\":\"FEwhat_to_watch\"")
        val response = RetrofitHelper.get(api.getBrowseResult(query), authenticated)
            ?: return emptyList()
        val options = MediaGroupOptions.create(MediaGroup.TYPE_HOME)
        val rows = mutableListOf<MediaGroup>(BrowseMediaGroup(response, options))
        response.getSections()?.forEach { section ->
            if (section != null) rows.add(RichSectionMediaGroup(section, options))
        }
        return rows.filterNot { it.isEmpty }
    }
}
