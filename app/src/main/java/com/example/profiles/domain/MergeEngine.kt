package com.example.profiles.domain

/** One local record in the merge screen. */
data class MergeItem(
    val kind: RecordKind,
    val localId: String,
    val label: String,
    val details: String = "",
    val builtInKey: String? = null,
    val include: Boolean = true,
    val targetId: String? = null,     // null = add as new
    val locked: Boolean = false       // built-in records always match themselves
)

/** A record on the other side that a local record can be matched with. */
data class MergeOption(val id: String, val label: String, val details: String = "", val builtInKey: String? = null)

data class MergeResult(val data: DataSet, val ops: List<ChangeOp>)

/**
 * Combines local data (e.g. the guest's) with target data (the account's / the server's).
 * The target stays the base; included local records are added, matched ones overwrite their match.
 */
object MergeEngine {

    fun plan(local: DataSet, target: DataSet): List<MergeItem> {
        val groups = local.groups.map { g ->
            val match = target.groups.find { it.id == g.id }
                ?: target.groups.find { !g.isDefault && !it.isDefault && it.name.equals(g.name, ignoreCase = true) }
            MergeItem(
                kind = RecordKind.GROUP, localId = g.id, label = g.name,
                builtInKey = if (g.isDefault) "no_group" else null,
                targetId = match?.id, locked = g.isDefault
            )
        }
        val fields = local.fields.map { f ->
            val match = target.fields.find { it.id == f.id }
                ?: target.fields.find { it.name.equals(f.name, ignoreCase = true) }
            MergeItem(
                kind = RecordKind.FIELD, localId = f.id, label = f.name, builtInKey = f.builtInKey,
                targetId = match?.id, locked = !f.deletable
            )
        }
        val persons = local.persons.sortedBy { it.firstName.lowercase() }.map { p ->
            val match = target.persons.find { it.id == p.id }
                ?: target.persons.find {
                    it.firstName.equals(p.firstName, true) && it.surname.equals(p.surname, true) &&
                        it.birthDate == p.birthDate
                }
            MergeItem(
                kind = RecordKind.PERSON, localId = p.id, label = p.fullName,
                details = p.birthDate.toString(), targetId = match?.id
            )
        }
        return groups + fields + persons
    }

    fun options(kind: RecordKind, target: DataSet): List<MergeOption> = when (kind) {
        RecordKind.GROUP -> target.groups.filter { !it.isDefault }.map { MergeOption(it.id, it.name) }
        RecordKind.FIELD -> target.fields.map { MergeOption(it.id, it.name, builtInKey = it.builtInKey) }
        RecordKind.PERSON -> target.persons.sortedBy { it.firstName.lowercase() }
            .map { MergeOption(it.id, it.fullName, it.birthDate.toString()) }
    }

    fun apply(local: DataSet, target: DataSet, items: List<MergeItem>): MergeResult {
        val chosen = items.associateBy { it.kind to it.localId }
        fun finalId(kind: RecordKind, localId: String): String? {
            val item = chosen[kind to localId] ?: return null
            if (!item.include) return null
            return item.targetId ?: localId
        }

        val ops = mutableListOf<ChangeOp>()

        val groups = target.groups.associateBy { it.id }.toMutableMap()
        local.groups.forEach { g ->
            val id = finalId(RecordKind.GROUP, g.id) ?: return@forEach
            val merged = g.copy(id = id, isDefault = g.isDefault || groups[id]?.isDefault == true)
            groups[id] = merged
            ops += ChangeOp.UpsertGroup(merged)
        }
        if (groups.values.none { it.isDefault }) {
            groups[BuiltIn.NO_GROUP_ID] = Group(BuiltIn.NO_GROUP_ID, "No group", isDefault = true)
        }
        val defaultGroupId = groups.values.first { it.isDefault }.id

        val fields = target.fields.associateBy { it.id }.toMutableMap()
        var nextPosition = (target.fields.maxOfOrNull { it.position } ?: -1) + 1
        local.fields.forEach { f ->
            val id = finalId(RecordKind.FIELD, f.id) ?: return@forEach
            val existing = fields[id]
            val merged = f.copy(id = id, position = existing?.position ?: nextPosition++)
            fields[id] = merged
            ops += ChangeOp.UpsertField(merged)
        }

        val persons = target.persons.associateBy { it.id }.toMutableMap()
        local.persons.forEach { p ->
            val id = finalId(RecordKind.PERSON, p.id) ?: return@forEach
            val merged = p.copy(
                id = id,
                groupId = finalId(RecordKind.GROUP, p.groupId)?.takeIf { it in groups } ?: defaultGroupId,
                values = p.values.mapNotNull { (fieldId, value) ->
                    finalId(RecordKind.FIELD, fieldId)?.takeIf { it in fields }?.let { it to value }
                }.toMap()
            )
            persons[id] = merged
            ops += ChangeOp.UpsertPerson(merged)
        }

        return MergeResult(DataSet(groups.values.toList(), fields.values.toList(), persons.values.toList()), ops)
    }
}
