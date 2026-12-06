package dev.sifrekasa.core.vault

import dev.sifrekasa.core.model.VaultData

data class MergeResult(val data: VaultData, val added: Int, val updated: Int, val unchanged: Int)

object VaultMerge {
    /**
     * İçe aktarılan kayıtları (şifre, not, kart) mevcut kasayla birleştirir. Hiçbir kayıt silinmez.
     * Aynı kimlikli kayıtta daha yeni [updatedAt] kazanır; eşitlikte mevcut kayıt kalır.
     * Kasanın kendi ayarları (yedek anahtarı, eşleştirilmiş tarayıcılar) içe aktarımdan etkilenmez.
     */
    fun merge(current: VaultData, imported: VaultData): MergeResult {
        var added = 0
        var updated = 0
        var unchanged = 0

        fun <T> mergeList(existing: List<T>, incoming: List<T>, idOf: (T) -> String, updatedAtOf: (T) -> Long): List<T> {
            val byId = LinkedHashMap(existing.associateBy(idOf))
            for (item in incoming) {
                val id = idOf(item)
                val prev = byId[id]
                when {
                    prev == null -> { byId[id] = item; added++ }
                    updatedAtOf(item) > updatedAtOf(prev) -> { byId[id] = item; updated++ }
                    else -> unchanged++
                }
            }
            return byId.values.toList()
        }

        val entries = mergeList(current.entries, imported.entries, { it.id }, { it.updatedAt })
        val notes = mergeList(current.notes, imported.notes, { it.id }, { it.updatedAt })
        val cards = mergeList(current.cards, imported.cards, { it.id }, { it.updatedAt })

        return MergeResult(
            data = current.copy(entries = entries, notes = notes, cards = cards),
            added = added,
            updated = updated,
            unchanged = unchanged,
        )
    }
}
