package com.safa.app.data

/** سياسة الإخفاء المشتركة بين المكتبة والقوائم: لا تلمس الملفات ولا عضوية القوائم. */
internal object HiddenTrackRules {
    fun visibleIds(ids: List<Long>, hidden: Set<Long>): List<Long> =
        ids.filterNot { it in hidden }

    /** مجموعة مختلطة تُخفى كلها؛ مجموعة مخفية بالكامل تُظهر كلها. */
    fun toggleSelected(hidden: Set<Long>, selected: Set<Long>): Set<Long> = when {
        selected.isEmpty() -> hidden
        hidden.containsAll(selected) -> hidden - selected
        else -> hidden + selected
    }
}
