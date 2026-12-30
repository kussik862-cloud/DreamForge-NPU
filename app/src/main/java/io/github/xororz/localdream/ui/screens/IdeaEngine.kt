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
        Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(name) + "[а-я]{0,2}(?![\\p{L}\\p{N}])").containsMatchIn(idea)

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
        return found to rest.trim()
    }

    fun request(idea: String, asText: Boolean, current: String): String {
        val (text, order) = split(idea)
        val (known, _) = characters(text)
        return buildString {
            append("You write prompts for an anime image model. Use ONLY what the idea says. ")
            append("Never add mood, genre, style, lighting or background that was not requested. ")
            append("If a character is named, name their series and canonical appearance. ")
            if (known.isNotEmpty()) append("Include these tags unchanged: ${known.joinToString(", ")}. ")
            if (current.isNotBlank()) append("Current prompt: $current. Change only what is asked. ")
            if (asText) {
                append("Reply as: POSITIVE: one or two short English sentences NEGATIVE: tag, tag ")
            } else {
                append("Reply as: POSITIVE: tag, tag NEGATIVE: tag, tag (English tags, at most 18 positive). ")
            }
            if (order.isNotBlank()) append("The user tells you directly, obey it: $order. ")
            append("Idea: $text")
        }
    }

    fun clean(positive: String, idea: String): String {
        val (text, order) = split(idea)
        val asked = (RuTranslator.translate(text) + " " + order).lowercase()
        val (known, _) = characters(text)
        val mine = known.flatMap { it.split(", ") }
        val extra = positive.split(',').map { it.trim() }.filter { tag ->
            val words = tag.lowercase().split(' ')
            tag.isNotEmpty() && tag !in mine && UNASKED.none { it in words && it !in asked }
        }
        return (mine + extra).distinct().joinToString(", ")
    }

    fun quick(idea: String): String {
        val (text, _) = split(idea)
        val (known, rest) = characters(text)
        val other = RuTranslator.translate(rest).split(',', '.', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        return (known.flatMap { it.split(", ") } + other).distinct().joinToString(", ")
    }
}
