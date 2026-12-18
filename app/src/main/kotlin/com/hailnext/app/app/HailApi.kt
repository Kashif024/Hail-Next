package com.hailnext.app.app

import android.content.Intent
import com.hailnext.app.BuildConfig

object HailApi {
    /** @since 0.5.0 */
    const val ACTION_LAUNCH = "${BuildConfig.APPLICATION_ID}.action.LAUNCH"

    /** @since 0.5.0 */
    const val ACTION_FREEZE = "${BuildConfig.APPLICATION_ID}.action.FREEZE"

    /** @since 0.5.0 */
    const val ACTION_UNFREEZE = "${BuildConfig.APPLICATION_ID}.action.UNFREEZE"

    /** @since 1.1.0 */
    const val ACTION_FREEZE_TAG = "${BuildConfig.APPLICATION_ID}.action.FREEZE_TAG"

    /** @since 1.1.0 */
    const val ACTION_UNFREEZE_TAG = "${BuildConfig.APPLICATION_ID}.action.UNFREEZE_TAG"

    /** @since 0.5.0 */
    const val ACTION_FREEZE_ALL = "${BuildConfig.APPLICATION_ID}.action.FREEZE_ALL"

    /** @since 0.5.0 */
    const val ACTION_UNFREEZE_ALL = "${BuildConfig.APPLICATION_ID}.action.UNFREEZE_ALL"

    /** @since 1.0.0 */
    const val ACTION_FREEZE_NON_WHITELISTED =
        "${BuildConfig.APPLICATION_ID}.action.FREEZE_NON_WHITELISTED"

    /** @since 1.3.0 */
    const val ACTION_FREEZE_AUTO = "${BuildConfig.APPLICATION_ID}.action.FREEZE_AUTO"

    /** @since 0.6.0 */
    const val ACTION_LOCK = "${BuildConfig.APPLICATION_ID}.action.LOCK"

    /** @since 0.6.0 */
    const val ACTION_LOCK_FREEZE = "${BuildConfig.APPLICATION_ID}.action.LOCK_FREEZE"

    const val ACTION_PAUSE_AUTO_FREEZE = "${BuildConfig.APPLICATION_ID}.action.PAUSE_AUTO_FREEZE"
    const val ACTION_RESUME_AUTO_FREEZE = "${BuildConfig.APPLICATION_ID}.action.RESUME_AUTO_FREEZE"
    const val ACTION_ADD_AND_FREEZE = "${BuildConfig.APPLICATION_ID}.action.ADD_AND_FREEZE"
    const val ACTION_OPEN_TAG_FOLDER = "${BuildConfig.APPLICATION_ID}.action.OPEN_TAG_FOLDER"
    const val ACTION_LAUNCH_SHORTCUT = "${BuildConfig.APPLICATION_ID}.action.LAUNCH_SHORTCUT"
    const val EXTRA_SHORTCUT_ID = "shortcut_id"

    fun getIntentForPackage(action: String, packageName: String) =
        Intent(action).setPackage(BuildConfig.APPLICATION_ID).putExtra(HailData.KEY_PACKAGE, packageName)

    fun getIntentForShortcut(shortcutId: String) =
        Intent(ACTION_LAUNCH_SHORTCUT).setPackage(BuildConfig.APPLICATION_ID).putExtra(EXTRA_SHORTCUT_ID, shortcutId)

    fun Intent.addTag(tag: String) = putExtra(HailData.KEY_TAG, tag)

    fun getIntentForTag(action: String, tag: String) =
        Intent(action).setPackage(BuildConfig.APPLICATION_ID).addTag(tag)
}