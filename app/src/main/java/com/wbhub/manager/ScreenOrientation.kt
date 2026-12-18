package com.wbhub.manager

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo

/**
 * 屏幕方向偏好：跟随系统 / 竖屏模式 / 横屏模式。
 * 偏好存普通 SharedPreferences（无敏感信息）；切换立即应用到当前 Activity 并持久化，
 * 主题切换重建或下次启动时由 [apply] 自动恢复。
 */
object ScreenOrientation {
    const val MODE_SYSTEM = 0
    const val MODE_PORTRAIT = 1
    const val MODE_LANDSCAPE = 2

    private const val PREFS = "wbhub_screen"
    private const val KEY_MODE = "orientation"

    fun mode(ctx: Context): Int {
        val m = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_MODE, MODE_SYSTEM)
        return if (m in MODE_SYSTEM..MODE_LANDSCAPE) m else MODE_SYSTEM
    }

    fun label(mode: Int): String = when (mode) {
        MODE_PORTRAIT -> "竖屏模式"
        MODE_LANDSCAPE -> "横屏模式"
        else -> "跟随系统"
    }

    fun note(ctx: Context, mode: Int): String = when (mode) {
        MODE_PORTRAIT -> "当前：竖屏模式 · 固定竖屏显示，偏好保存在本机。"
        MODE_LANDSCAPE -> "当前：横屏模式 · 固定横屏显示，偏好保存在本机。"
        else -> "当前：跟随系统 · 随系统旋转设置自动切换，偏好保存在本机。"
    }

    /** 把偏好应用到 Activity；跟随系统 = 交还系统默认（受系统自动旋转 / 方向锁定控制）。 */
    fun apply(activity: Activity, mode: Int = mode(activity)) {
        activity.requestedOrientation = when (mode) {
            MODE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            MODE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun setMode(activity: Activity, newMode: Int) {
        val safe = if (newMode in MODE_SYSTEM..MODE_LANDSCAPE) newMode else MODE_SYSTEM
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_MODE, safe).apply()
        apply(activity, safe)
    }
}
