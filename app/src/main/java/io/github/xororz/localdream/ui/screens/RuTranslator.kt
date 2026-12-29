package io.github.xororz.localdream.ui.screens

/** Instant offline Russian -> English for image prompts. A tag dictionary, not a full translator. */
internal object RuTranslator {
    val CYRILLIC = Regex("[\\u0400-\\u04FF]")

    private const val PHRASES = """
крупный план=close-up;в полный рост=full body;по пояс=upper body;смотрит на зрителя=looking at viewer;смотрит в камеру=looking at viewer;
вид сзади=from behind;вид сбоку=from side;вид сверху=from above;вид снизу=from below;длинные волосы=long hair;короткие волосы=short hair;
лучшее качество=best quality;высокое качество=high quality;мягкий свет=soft lighting;золотой час=golden hour;два человека=2people;
две девушки=2girls;два парня=2boys;один человек=solo;на заднем плане=in the background;задний фон=background;хвостик=ponytail;
кошачьи уши=cat ears;школьная форма=school uniform;ночной город=night city;звездное небо=starry sky
"""

    // Stems; a word matches when it starts with the stem and adds at most 4 letters.
    private const val WORDS = """
девушк=1girl;девочк=1girl;женщин=woman;парен=1boy;парн=1boy;мальчик=1boy;мужчин=man;человек=person;люди=people;эльф=elf;ангел=angel;демон=demon;
рыцар=knight;маг=mage;ведьм=witch;принцесс=princess;самура=samurai;ниндзя=ninja;робот=robot;киборг=cyborg;вампир=vampire;дракон=dragon;
кот=cat;кошк=cat;собак=dog;волк=wolf;лис=fox;птиц=bird;лошад=horse;кролик=rabbit;рыб=fish;бабочк=butterfly;
волос=hair;глаз=eyes;лиц=face;губ=lips;улыбк=smile;улыба=smiling;рук=hands;ног=legs;крыл=wings;хвост=tail;рог=horns;уши=ears;
рыж=red;красн=red;син=blue;голуб=light blue;зелен=green;желт=yellow;черн=black;бел=white;розов=pink;фиолетов=purple;оранжев=orange;
серебрист=silver;золот=gold;сер=grey;коричнев=brown;блондин=blonde;темн=dark;светл=light;разноцветн=multicolored;
длинн=long;коротк=short;больш=big;маленьк=small;высок=tall;красив=beautiful;мил=cute;грустн=sad;весел=happy;серьезн=serious;злой=angry;злая=angry;
плать=dress;рубашк=shirt;футболк=t-shirt;юбк=skirt;брюк=pants;джинс=jeans;куртк=jacket;пальто=coat;толстовк=hoodie;костюм=suit;
кимоно=kimono;доспех=armor;плащ=cape;шляп=hat;очк=glasses;наушник=headphones;перчатк=gloves;сапог=boots;туфл=shoes;галстук=necktie;
шарф=scarf;корон=crown;маск=mask;купальник=swimsuit;форм=uniform;
меч=sword;катан=katana;щит=shield;посох=staff;зонт=umbrella;книг=book;цвет=flowers;роз=rose;свеч=candle;гитар=guitar;телефон=phone;чашк=cup;кофе=coffee;
стоит=standing;стоящ=standing;сидит=sitting;сидящ=sitting;лежит=lying;бежит=running;бегущ=running;идет=walking;прыга=jumping;летит=flying;летящ=flying;
танцу=dancing;спит=sleeping;читает=reading;пьет=drinking;держит=holding;обнима=hugging;смотрит=looking;поза=pose;динамичн=dynamic;
лес=forest;дерев=tree;гор=mountain;мор=sea;океан=ocean;пляж=beach;рек=river;озер=lake;водопад=waterfall;неб=sky;облак=clouds;
солнц=sun;лун=moon;звезд=stars;дожд=rain;снег=snow;туман=fog;огонь=fire;огн=fire;вод=water;трав=grass;пол=field;сад=garden;
город=city;улиц=street;дом=house;замок=castle;замк=castle;храм=temple;комнат=room;кафе=cafe;школ=school;крыш=rooftop;мост=bridge;
космос=space;пустын=desert;пещер=cave;окн=window;кроват=bed;стол=table;стул=chair;машин=car;поезд=train;корабл=ship;
весн=spring;лет=summer;осен=autumn;зим=winter;утр=morning;день=day;вечер=evening;ноч=night;закат=sunset;рассвет=sunrise;
аниме=anime style;манг=manga;реализм=photorealistic;реалистичн=realistic;фотограф=photo;рисунок=drawing;акварел=watercolor;масл=oil painting;
эскиз=sketch;пиксел=pixel art;киберпанк=cyberpunk;фэнтези=fantasy;стимпанк=steampunk;ретро=retro;стил=style;кино=cinematic;
свет=light;освещен=lighting;тен=shadows;неон=neon;ярк=vivid colors;пастел=pastel colors;мрачн=gloomy;уютн=cozy;
фон=background;детальн=detailed;качеств=quality;портрет=portrait;пейзаж=scenery;размыт=blurry;четк=sharp focus;
в=in;на=on;с=with;со=with;и=and;у=by;под=under;над=above;перед=in front of;за=behind;около=near;возле=near;без=without;
"""

    private fun table(source: String): Map<String, String> =
        source.split(';').map { it.trim() }.filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }

    private val phrases = table(PHRASES)
    private val words = table(WORDS)
    private val exactOnly = setOf("в", "на", "с", "со", "и", "у", "под", "над", "за", "без", "маг", "кот", "пол", "лет", "гор", "сер", "мил", "бел", "син", "рог", "сад", "дом", "лес", "лис", "фон", "тен")
    private val word = Regex("[а-я\\-]+")

    private fun lookup(w: String): String? {
        words[w]?.let { return it }
        for (length in w.length downTo 3) {
            val stem = w.substring(0, length)
            val found = words[stem] ?: continue
            val extra = w.length - length
            val limit = if (stem in exactOnly) 2 else 4
            if (extra <= limit && !(stem.length == 1)) return found
        }
        return null
    }

    fun translate(text: String): String = text.split(',').joinToString(",") { part ->
        if (!CYRILLIC.containsMatchIn(part)) return@joinToString part
        var value = part.lowercase().replace('ё', 'е')
        phrases.forEach { (ru, en) -> value = value.replace(ru, en) }
        val lead = if (part.startsWith(" ")) " " else ""
        lead + word.replace(value) { match -> lookup(match.value) ?: match.value }.trim()
    }
}
