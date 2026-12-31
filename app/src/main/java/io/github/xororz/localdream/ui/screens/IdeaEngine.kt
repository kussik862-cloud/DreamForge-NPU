package io.github.xororz.localdream.ui.screens

/** Turns an idea into a prompt without inventing things the user did not ask for. */
internal object IdeaEngine {
    // Russian and English names -> Danbooru tags the image model knows.
    private val CHARACTERS: List<Pair<List<String>, String>> = """
яэ мико|yae miko=yae miko, genshin impact, pink hair, long hair, purple eyes, fox ears
райден|сегун|raiden=raiden shogun, genshin impact, purple hair, long braid, purple eyes
ху тао|hu tao=hu tao (genshin impact), genshin impact, twintails, brown hair, red eyes, hat
гань юй|ганью|ganyu=ganyu (genshin impact), genshin impact, blue hair, horns, purple eyes
аяка|ayaka=kamisato ayaka, genshin impact, light blue hair, ponytail, blue eyes
нахида|nahida=nahida (genshin impact), genshin impact, white hair, green eyes, side ponytail
фурина|furina=furina (genshin impact), genshin impact, white hair, blue eyes, top hat
паймон|paimon=paimon (genshin impact), genshin impact, white hair, halo
чжун ли|zhongli=zhongli (genshin impact), genshin impact, 1boy, brown hair, orange eyes
светлячок|firefly=firefly (honkai: star rail), honkai: star rail, silver hair, long hair
кафка|kafka=kafka (honkai: star rail), honkai: star rail, purple hair, ponytail, sunglasses on head
акерон|acheron=acheron (honkai: star rail), honkai: star rail, purple hair, long hair, katana
мику|miku=hatsune miku, vocaloid, aqua hair, very long twintails, aqua eyes
рем|rem=rem (re:zero), re:zero, blue hair, short hair, blue eyes, maid
эмилия|emilia=emilia (re:zero), re:zero, silver hair, purple eyes, elf
асуна|asuna=asuna (sao), sword art online, orange hair, long hair, brown eyes
кирито|kirito=kirito, sword art online, 1boy, black hair, black coat
зеро ту|zero two=zero two (darling in the franxx), darling in the franxx, pink hair, red horns, green eyes
макима|makima=makima (chainsaw man), chainsaw man, red hair, braided ponytail, yellow ringed eyes
пауэр=power (chainsaw man), chainsaw man, blonde hair, red horns
денджи|denji=denji (chainsaw man), chainsaw man, 1boy, blonde hair
фрирен|frieren=frieren, sousou no frieren, white hair, twintails, green eyes, elf
ферн|fern=fern (sousou no frieren), sousou no frieren, purple hair, long hair
марин|marin=kitagawa marin, sono bisque doll wa koi wo suru, blonde hair, long hair
йор|yor=yor briar, spy x family, black hair, red eyes, hairband
аня|anya=anya (spy x family), spy x family, pink hair, green eyes, child
наруто|naruto=uzumaki naruto, naruto, 1boy, blonde hair, blue eyes, whisker markings
хината|hinata=hyuuga hinata, naruto, dark blue hair, white eyes
сакура харуно|sakura haruno=haruno sakura, naruto, pink hair, green eyes
саске|sasuke=uchiha sasuke, naruto, 1boy, black hair
годжо|gojo=gojou satoru, jujutsu kaisen, 1boy, white hair, blue eyes, blindfold
сукуна|sukuna=ryoumen sukuna (jujutsu kaisen), jujutsu kaisen, 1boy, pink hair, facial tattoo
нэзуко|незуко|nezuko=kamado nezuko, kimetsu no yaiba, black hair, pink eyes, bamboo muzzle
танджиро|tanjiro=kamado tanjirou, kimetsu no yaiba, 1boy, red hair, scar
микаса|mikasa=mikasa ackerman, shingeki no kyojin, black hair, short hair, red scarf
леви|levi=levi (shingeki no kyojin), shingeki no kyojin, 1boy, black hair, undercut
2b|2б=2b (nier:automata), nier:automata, white hair, black blindfold, black dress
тифа|tifa=tifa lockhart, final fantasy vii, black hair, long hair, red eyes
саммер=summer smith, rick and morty
аска|asuka=souryuu asuka langley, neon genesis evangelion, orange hair, blue eyes
рей аянами|rei ayanami=ayanami rei, neon genesis evangelion, blue hair, red eyes
""".trim().lines().map { line ->
        val names = line.substringBefore('=').split('|')
        names to line.substringAfter('=')
    }

    // Small models love to add these; they stay only if the idea asks for them.
    private val UNASKED = listOf(
        "dark", "fantasy", "mysterious", "epic", "dramatic", "cinematic", "gothic", "moody",
        "magical", "ethereal", "horror", "cyberpunk", "neon", "night",
    )

    private val QUOTED = Regex("\"([^\"]*)\"|«([^»]*)»|“([^”]*)”")

    /** Text in quotes is an instruction for the assistant, the rest is the idea. */
    fun split(input: String): Pair<String, String> {
        val order = QUOTED.findAll(input).joinToString(". ") { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty() }
        return QUOTED.replace(input, " ").trim() to order
    }

    private fun matches(idea: String, name: String): Boolean =
        Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(name) + (if (name.length > 3) "[а-я]{0,2}" else "[ауе]?") + "(?![\\p{L}\\p{N}])").containsMatchIn(idea)

    // Thousands of characters from the tagger's selected_tags.csv: tag words to tag, popular first.
    private var library: List<Pair<List<String>, String>> = emptyList()

    fun learn(file: java.io.File) {
        if (library.isNotEmpty() || !file.exists()) return
        library = runCatching {
            file.readLines().drop(1).map { it.split(',') }
                .filter { it.size >= 4 && it[2] == "4" }
                .sortedByDescending { it[3].toIntOrNull() ?: 0 }
                .map { cells ->
                    val words = cells[1].substringBefore("_(").split('_').filter { it.isNotEmpty() }
                    words to cells[1].replace('_', ' ').replace("(", "\\(").replace(")", "\\)")
                }
        }.getOrDefault(emptyList())
    }

    private val LETTERS = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "j", 'з' to "z", 'и' to "i",
        'й' to "i", 'к' to "k", 'л' to "r", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s",
        'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "sh",
        'ы' to "y", 'э' to "e", 'ю' to "yu", 'я' to "ya",
    )

    /** Russian spelling of a name in latin letters, with the variants Japanese names usually need. */
    private fun latin(word: String): Set<String> {
        if (!RuTranslator.CYRILLIC.containsMatchIn(word)) return setOf(word)
        fun spell(value: String, l: String) = value.map { if (it == 'л') l else LETTERS[it] ?: "" }.joinToString("")
        val japanese = word.replace("дзи", "ji").replace("дж", "j").replace("си", "shi").replace("ти", "chi")
        return setOf(spell(word, "r"), spell(word, "l"), spell(japanese, "r"), spell(japanese, "l"))
    }

    private fun fromLibrary(idea: String): List<String> {
        val words = Regex("[\\p{L}\\p{N}]+").findAll(idea).flatMap { latin(it.value) }.toSet()
        val found = mutableListOf<String>()
        val used = mutableSetOf<String>()
        for ((name, tag) in library) {
            val single = name.size == 1
            if (name.isEmpty() || (single && name[0].length < 5)) continue
            if (name.all { it in words } && name.none { it in used }) {
                found.add(tag)
                used.addAll(name)
                if (found.size == 4) break
            }
        }
        return found
    }

    /** Known characters found in the idea, and the idea without their names. */
    fun characters(idea: String): Pair<List<String>, String> {
        var rest = idea.lowercase().replace('ё', 'е')
        val found = mutableListOf<String>()
        CHARACTERS.forEach { (names, tags) ->
            val hit = names.firstOrNull { matches(rest, it) }
            if (hit != null) {
                found.add(tags)
                rest = rest.replace(hit, " ")
            }
        }
        if (found.isEmpty()) {
            fromLibrary(rest).forEach { tag ->
                found.add(tag)
                tag.substringBefore(" \\(").split(' ').forEach { rest = rest.replace(it, " ") }
            }
        }
        // Name and series only, unless the user asks how the character looks.
        val wanted = if (wantsLook(idea)) found else found.map { it.split(", ").take(2).joinToString(", ") }
        return wanted to rest.trim()
    }

    fun wantsLook(idea: String): Boolean =
        listOf("внешност", "одежд", "как выглядит", "appearance", "outfit").any { it in idea.lowercase() }

    private val LOOK = listOf("hair", "eyes", "ears", "tail", "skin", "breasts", "twintails", "ponytail")

    private val CLOSE = listOf("портрет", "крупн", "по пояс", "лицо", "аватар", "portrait", "close-up", "closeup", "upper body", "headshot")
    private val ACTIONS = listOf(
        listOf("гуля", "прогул", "идет", "идёт", "шага", "walk", "stroll") to "walking",
        listOf("бежит", "бега", "running") to "running",
        listOf("сидит", "сидя", "sitting") to "sitting",
        listOf("лежит", "лежа", "lying") to "lying",
        listOf("танцу", "танец", "dancing") to "dancing",
        listOf("прыга", "прыжок", "jumping") to "jumping",
    )
    private val PLACES = listOf(
        "улиц", "город", "парк", "мост", "площад", "набережн", "пляж", "горах", "дорог",
        "street", "city", "park", "bridge", "beach", "forest", "road",
    )

    /** A walk or a place means the viewer wants to see the whole figure and the surroundings. */
    fun framing(idea: String): List<String> {
        val text = split(idea).first.lowercase()
        if (CLOSE.any { it in idea.lowercase() }) return emptyList()
        val words = text.split(Regex("[^\\p{L}-]+"))
        fun has(stem: String) = words.any { it.startsWith(stem) }
        val actions = ACTIONS.filter { (stems, _) -> stems.any { has(it) } }.map { it.second }
        val nature = setOf("лес", "лесу", "поле", "поля")
        if (actions.isEmpty() && PLACES.none { has(it) } && words.none { it in nature }) return emptyList()
        return listOf("full body", "wide shot") + actions
    }

    fun request(idea: String, asText: Boolean, current: String): String {
        val (text, order) = split(idea)
        val (known, _) = characters(text)
        val look = wantsLook(idea)
        return buildString {
            append("You write prompts for an anime image model. The attached picture is blank, ignore it. ")
            append("Use ONLY what the idea asks for. Do not add mood, genre, style, lighting or background on your own. ")
            if (look) {
                append("Describe the appearance and clothes of the character. ")
            } else {
                append("For a named character write only the name and the series. Do NOT describe hair, eyes, body or clothes. ")
            }
            val frame = framing(idea)
            if (frame.isNotEmpty()) {
                append("This is a whole scene, not a portrait: ${frame.joinToString(", ")}, with the surroundings visible. ")
            }
            if (known.isNotEmpty()) append("Characters: ${known.joinToString("; ")}. ")
            if (current.isNotBlank()) append("Current prompt: $current. Change only what is asked. ")
            if (order.isNotBlank()) append("The user tells you directly, obey it: $order. ")
            append("Idea: $text. ")
            if (asText) {
                append("Answer in English with at most 3 short sentences that describe only what is visible. ")
                append("No feelings, story, mission or atmosphere talk. ")
                append("No tag lists, no labels, no negative prompt. Finish the last sentence.")
            } else {
                append("Answer exactly as: POSITIVE: tag, tag NEGATIVE: tag, tag ")
                append("(English Danbooru tags, no sentences, only as many as needed).")
            }
        }
    }

    fun clean(positive: String, idea: String): String {
        val (text, order) = split(idea)
        val asked = (RuTranslator.translate(text) + " " + order).lowercase()
        val look = wantsLook(idea)
        val (known, _) = characters(text)
        val mine = known.flatMap { it.split(", ") }
        val extra = positive.split(',').map { it.trim() }.filter { tag ->
            val words = tag.lowercase().split(' ')
            tag.isNotEmpty() && tag !in mine && UNASKED.none { it in words && it !in asked } &&
                (look || LOOK.none { it in words && it !in asked })
        }
        val frame = framing(idea)
        val scene = if (frame.isEmpty()) {
            extra
        } else {
            extra.filter { it.lowercase() !in setOf("portrait", "close-up", "upper body", "looking at viewer") }
        }
        return (mine + frame + scene).distinct().joinToString(", ")
    }

    fun quick(idea: String): String {
        val (text, _) = split(idea)
        val (known, rest) = characters(text)
        val other = RuTranslator.translate(rest).split(',', '.', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        return (known.flatMap { it.split(", ") } + framing(idea) + other).distinct().joinToString(", ")
    }
}
