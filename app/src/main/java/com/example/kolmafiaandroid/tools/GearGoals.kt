package com.example.kolmafiaandroid.tools

/** What a person can ask the maximizer for, shared by the Gear page ("best gear for") and the Maximizer. */
object GearGoals {
    private val elements = listOf("Hot", "Cold", "Spooky", "Stench", "Sleaze")
    private val elementalGoals = elements.flatMap { element ->
        val key = element.lowercase()
        listOf(
            "$element weapon damage" to "kolmob:$key-damage",
            "$element spell damage" to "kolmob:$key-spell-damage",
        )
    }
    val elementalDamageStats = elementalGoals.map { it.first }
    fun elementalStat(expr: String): String? = elementalGoals.firstOrNull { it.second == expr.replace("kolmob:sea-", "kolmob:") }?.first

    // Alias native KoLmafia history and presets to the same visible name, not a duplicate option.
    private val elementalAliases = elements.flatMap { element ->
        val key = element.lowercase()
        listOf(
            "$key damage" to "$element weapon damage", "$key dmg" to "$element weapon damage",
            "$key spell damage" to "$element spell damage", "$key spell dmg" to "$element spell damage",
        )
    }.toMap()

    private val presets = listOf(
        "Overall combat (class-aware)" to "kolmob:combat",
        "Melee combat" to "kolmob:melee",
        "Spell combat" to "kolmob:spell",
        "Ranged combat" to "kolmob:ranged",
        "Survival / tank" to "kolmob:survival",
        "Underwater combat (class-aware)" to "kolmob:sea-combat",
        "Underwater melee combat" to "kolmob:sea-melee",
        "Underwater spell combat" to "kolmob:sea-spell",
        "Underwater ranged combat" to "kolmob:sea-ranged",
        "Underwater survival / tank" to "kolmob:sea-survival",
        "Underwater questing (combat + items)" to "kolmob:sea-quest",
        "Underwater item drop" to "kolmob:sea-item",
        "Underwater meat drop" to "kolmob:sea-meat",
        "Underwater meat & items" to "kolmob:sea-farm",
        "Underwater more combats" to "kolmob:sea-more-combats",
        "Underwater fewer combats" to "kolmob:sea-fewer-combats",
        "Mer-kin Gladiatorial Gear — combat" to "kolmob:sea-gladiator",
        "Mer-kin Scholar's Vestments — spells" to "kolmob:sea-scholar",
        "Rollover adventures" to "adv",
        "Item drop" to "item drop",
        "Meat drop" to "meat drop",
        "Main stat" to "mainstat",
        "Stat gains (main stat exp)" to "exp",
        "Muscle" to "muscle",
        "Mysticality" to "mysticality",
        "Moxie" to "moxie",
        "More combats (+combat rate)" to "combat rate",
        "Fewer combats (-combat rate)" to "-combat",
        "Initiative" to "init",
        "Max HP" to "hp",
        "Max MP" to "mp",
        "Monster level (+)" to "ml",
        "Monster level (-)" to "-ml",
        "Weapon damage" to "weapon damage",
        "Spell damage" to "spell damage",
    ) + elementalGoals + listOf(
        "Damage absorption" to "damage absorption",
        "Familiar weight" to "familiar weight",
        "HP regen" to "hp regen",
        "MP regen" to "mp regen",
    )

    private val seaElements = elementalGoals.map { (name, key) ->
        "Underwater ${name.lowercase()}" to key.replace("kolmob:", "kolmob:sea-")
    }
    val list = presets.filterNot { isSea(it.second) } + presets.filter { isSea(it.second) } + seaElements

    fun pairedIndex(expression: String, goals: List<Pair<String, String>>): Int {
        val key = expression.removePrefix("kolmob:").removePrefix("sea-")
        val match = when (key) {
            "item drop" -> "item"
            "meat drop" -> "meat"
            "combat rate" -> "more-combats"
            "-combat" -> "fewer-combats"
            else -> key
        }
        return goals.indexOfFirst {
            val target = it.second.removePrefix("kolmob:").removePrefix("sea-")
            target == match || target == "$match drop" ||
                (match == "more-combats" && target == "combat rate") ||
                (match == "fewer-combats" && target == "-combat")
        }.coerceAtLeast(0)
    }

    // plain names for KoLmafia's own presets (maximizerList); anything else shows as the expression itself
    private val names: Map<String, String> = list.associate { it.second to it.first } + mapOf(
        "mainstat" to "Main stat", "mus" to "Muscle", "mys" to "Mysticality", "mox" to "Moxie",
        "familiar weight" to "Familiar weight", "hp" to "Max HP", "mp" to "Max MP", "ml" to "Monster level (+)",
        "da" to "Damage absorption", "dr" to "Damage reduction", "+combat -tie" to "More combats (+combat rate)",
        "-combat -tie" to "Fewer combats (-combat rate)", "initiative" to "Initiative", "exp" to "Stat gains (main stat exp)", "mainstat exp" to "Stat gains (main stat exp)",
        "meat" to "Meat drop", "item" to "Item drop", "meat drop" to "Meat drop", "item drop" to "Item drop", "2.0 meat, 1.0 item" to "Meat and items",
        "item, sea" to "Underwater item drop", "meat, sea" to "Underwater meat drop", "weapon dmg" to "Weapon damage", "ranged dmg" to "Ranged damage",
        "elemental dmg" to "Elemental damage", "spell dmg" to "Spell damage", "adv" to "Rollover adventures",
        "pvp fights" to "PvP fights", "hot res" to "Hot resistance", "cold res" to "Cold resistance",
        "spooky res" to "Spooky resistance", "stench res" to "Stench resistance", "sleaze res" to "Sleaze resistance",
        "all res" to "All resistances", "mp regen" to "MP regen", "+four songs" to "Four songs",
    ) + elementalAliases

    fun isSea(expr: String) = expr.startsWith("kolmob:sea-")

    // KoLmafia also remembers the expanded weights in its history. Don't show our presets twice.
    fun isGenerated(expr: String): Boolean =
        expr.startsWith("0.18 hp, 0.08 mp, 0.45 init") || expr.startsWith("0.4 hp, 0.3 moxie, 2 dr") ||
            (expr.endsWith(", -equip \"sea mantle\", -equip \"sea cape\", -equip \"sea shawl\"") &&
                expr.substringBefore(", -equip ").lowercase() in elementalAliases) ||
            (expr.contains(", sea, switch ") && listOf("item", "meat", "2 meat", "combat rate", "-combat rate").any { expr.startsWith(it) })

    // The engine adds these exclusions to every ordinary land preset. Strip the generated
    // suffix from the label so the quick preset and its history entry do not appear twice.
    private val landGuardSuffix = ", -equip \"sea mantle\", -equip \"sea cape\", -equip \"sea shawl\""
    /** What to call an expression in a list. */
    fun label(expr: String): String {
        val base = expr.trim().removeSuffix(landGuardSuffix).trim()
        return names[base.lowercase()] ?: base
    }
}

