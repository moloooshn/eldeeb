package com.mohamedsaad.eldeeb.engine

/**
 * Which rows may be shown, and which have to go.
 *
 * Two kinds of row used to stay on screen for ever, and both made the buttons on them look dead:
 * a row he had cancelled, because the next poll put it back from aria2's stopped list; and a row
 * aria2 no longer knows at all, because the app was restarted under it. Neither is a download, so
 * neither is shown.
 */
object RowCleanup {

    /** Rows he has cancelled or deleted: gone, whatever aria2 still says about them. */
    fun withoutForgotten(items: List<DownloadItem>, forgotten: Set<String>): List<DownloadItem> =
        if (forgotten.isEmpty()) items else items.filterNot { it.gid in forgotten }

    /**
     * Rows the engine is no longer fetching: not in aria2's own lists, and not one of the rows the
     * app fetches itself (a stream, a page blob, the platform stack). [known] is every gid aria2
     * reported this pass.
     */
    fun withoutGone(
        items: List<DownloadItem>,
        known: Set<String>,
        keptByTheApp: (DownloadItem) -> Boolean,
    ): List<DownloadItem> = items.filter { it.gid in known || keptByTheApp(it) }

    /**
     * True when a row cannot be continued: nothing for aria2 to unpause, and no link to fetch it
     * again with. Such a row says so instead of leaving a button that does nothing.
     */
    fun cannotResume(item: DownloadItem?, url: String?): Boolean =
        item != null && url.isNullOrBlank() &&
            (item.status == DownloadItem.Status.PAUSED || item.status == DownloadItem.Status.ERROR)
}
