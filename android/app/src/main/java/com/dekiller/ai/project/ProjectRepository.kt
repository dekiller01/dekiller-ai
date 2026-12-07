package com.dekiller.ai.project

import android.content.Context

class ProjectRepository(context: Context) {

    private val settings = context.getSharedPreferences(
        "dekiller_projects",
        Context.MODE_PRIVATE
    )

    fun isLucyaEnabled(): Boolean {
        return settings.getBoolean("lucya_enabled", false)
    }

    fun setLucyaEnabled(enabled: Boolean) {
        settings.edit()
            .putBoolean("lucya_enabled", enabled)
            .apply()
    }

    fun getLucyaKnowledge(): String {
        return settings.getString("lucya_knowledge", "") ?: ""
    }

    fun saveLucyaKnowledge(content: String) {
        settings.edit()
            .putString("lucya_knowledge", content)
            .apply()
    }
}
