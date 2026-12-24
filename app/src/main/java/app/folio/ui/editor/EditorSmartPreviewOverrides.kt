package app.folio.ui.editor

import app.folio.core.ledger.ParsedEntry
import app.folio.core.ledger.ParsedField

internal data class SmartEntryOverride(
    val edited: ParsedEntry,
    val fields: Set<ParsedField> = emptySet(),
    val toAccount: Boolean = false,
)

internal data class SmartPreviewOverrides(
    val editsByKey: Map<String, SmartEntryOverride> = emptyMap(),
    val deletedKeys: Set<String> = emptySet(),
) {
    fun withEdit(
        key: String?,
        updated: ParsedEntry,
        change: String,
    ): SmartPreviewOverrides {
        if (key == null) return this
        val prev = editsByKey[key]
        val prevFields = prev?.fields.orEmpty()
        val nextFields = when (change) {
            "cat" -> prevFields + ParsedField.CATEGORY
            "acc" -> prevFields + ParsedField.ACCOUNT
            "date" -> prevFields + ParsedField.DATE
            else -> prevFields
        }
        return copy(
            editsByKey = editsByKey + (
                key to SmartEntryOverride(
                    edited = updated,
                    fields = nextFields,
                    toAccount = prev?.toAccount == true || change == "toAcc",
                )
                ),
        )
    }

    fun withRemoval(key: String?): SmartPreviewOverrides {
        if (key == null) return this
        return copy(
            editsByKey = editsByKey - key,
            deletedKeys = deletedKeys + key,
        )
    }

    fun mergeWithKeys(parsed: List<ParsedEntry>): Pair<List<ParsedEntry>, List<String>> {
        val freshKeys = smartEntryKeys(parsed)
        val merged = ArrayList<ParsedEntry>(parsed.size)
        val keys = ArrayList<String>(parsed.size)
        parsed.forEachIndexed { idx, fresh ->
            val key = freshKeys[idx]
            if (key !in deletedKeys) {
                merged.add(applyTo(fresh, editsByKey[key]))
                keys.add(key)
            }
        }
        return merged to keys
    }
}

private fun applyTo(fresh: ParsedEntry, o: SmartEntryOverride?): ParsedEntry {
    if (o == null) return fresh
    var out = fresh
    if (ParsedField.CATEGORY in o.fields) {
        out = out.copy(
            categoryId = o.edited.categoryId,
            categoryName = o.edited.categoryName,
            confidence = out.confidence + (ParsedField.CATEGORY to 1f),
        )
    }
    if (ParsedField.ACCOUNT in o.fields) {
        out = out.copy(
            accountId = o.edited.accountId,
            confidence = out.confidence + (ParsedField.ACCOUNT to 1f),
        )
    }
    if (o.toAccount) {
        out = out.copy(toAccountId = o.edited.toAccountId)
    }
    if (ParsedField.DATE in o.fields) {
        out = out.copy(date = o.edited.date)
    }
    return out
}

private fun smartEntryKeys(entries: List<ParsedEntry>): List<String> {
    val counts = HashMap<String, Int>()
    return entries.map { e ->
        val n = counts[e.rawSegment] ?: 0
        counts[e.rawSegment] = n + 1
        "${e.rawSegment}#$n"
    }
}
