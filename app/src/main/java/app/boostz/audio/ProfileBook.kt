package app.boostz.audio

/**
 * Règles des profils, sans dépendance Android. Chaque fonction renvoie la nouvelle liste, ou null
 * si la demande est refusée : la liste d'origine n'est alors pas touchée.
 */
object ProfileBook {
    const val MAX_NAME = 30

    fun cleanName(raw: String): String {
        val name = raw.trim().take(MAX_NAME)
        // Ne coupe pas un emoji en deux.
        return (if (name.lastOrNull()?.isHighSurrogate() == true) name.dropLast(1) else name).trim()
    }

    /** Enregistre un profil ; remplace celui qui porte déjà ce nom. Refusé si le nom est vide. */
    fun save(list: List<Profile>, name: String, state: EqState): List<Profile>? {
        val n = cleanName(name)
        if (n.isEmpty()) return null
        return list.filter { it.name != n } + Profile(n, state)
    }

    /** Refusé si le profil n'existe pas, ou si le nouveau nom est vide, inchangé ou déjà pris. */
    fun rename(list: List<Profile>, old: String, new: String): List<Profile>? {
        val n = cleanName(new)
        if (n.isEmpty() || n == old) return null
        if (list.none { it.name == old } || list.any { it.name == n }) return null
        return list.map { if (it.name == old) it.copy(name = n) else it }
    }

    /** Ajoute un profil reçu sans jamais remplacer un profil existant : « Rock », « Rock 2 »… */
    fun import(list: List<Profile>, name: String, state: EqState): List<Profile> {
        val base = cleanName(name).ifEmpty { "Import" }
        var n = base
        var i = 2
        while (list.any { it.name == n }) {
            val suffix = " $i"
            n = cleanName(base.take(MAX_NAME - suffix.length)) + suffix
            i++
        }
        return list + Profile(n, state)
    }

    fun delete(list: List<Profile>, name: String): List<Profile> = list.filter { it.name != name }
}
