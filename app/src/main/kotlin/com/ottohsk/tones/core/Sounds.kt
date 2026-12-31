package com.ottohsk.tones.core

/**
 * Sound pairs: initials and finals that are easy to mix up (s/sh, z/zh, c/ch,
 * and -i/-e as in shi/she). The learner says a word; the speech engine is told
 * "it is one of these" (the word as written, or the word with one syllable
 * swapped for its look-alike) and picks the closest. Each syllable that has a
 * look-alike is judged on its own, so the result says exactly which sound was off.
 */
enum class Contrast(val id: String, val label: String) {
    S_SH("ssh", "s · sh"),
    Z_ZH("zzh", "z · zh"),
    C_CH("cch", "c · ch"),
    I_E("ie", "-i · -e");

    companion object {
        fun byId(id: String): Contrast? = entries.firstOrNull { it.id == id }
    }
}

/**
 * One plain, single-reading character per syllable (base + tone), used to stand
 * for that syllable when the engine compares the two. A look-alike is only
 * offered when it has an entry here with the same tone, so tone never decides.
 */
private val REP: Map<String, String> = mapOf(
    // s / sh
    "shu1" to "书", "su1" to "苏", "shu4" to "树", "su4" to "速", "shan1" to "山", "san1" to "三",
    "shi4" to "是", "si4" to "四", "shi1" to "诗", "si1" to "私", "shao3" to "少", "sao3" to "扫",
    "san3" to "伞", "shan3" to "闪", "sen1" to "森", "shen1" to "深", "sui4" to "岁", "shui4" to "睡",
    "suan1" to "酸", "shuan1" to "拴", "sang1" to "桑", "shang1" to "伤", "se4" to "色", "she4" to "社",
    "shi2" to "十", "she2" to "蛇", "shi3" to "使", "she3" to "舍", "si3" to "死", "sou1" to "搜",
    "shou1" to "收", "shuo1" to "说", "suo1" to "缩", "sheng1" to "生", "seng1" to "僧", "sai4" to "赛",
    "shai4" to "晒", "suan4" to "算", "shuan4" to "涮",
    // z / zh
    "zhi1" to "知", "zi1" to "资", "zhi4" to "志", "zi4" to "字", "zhou3" to "肘", "zou3" to "走",
    "zhao3" to "找", "zao3" to "早", "zhai4" to "债", "zai4" to "在", "zheng1" to "争", "zeng1" to "增",
    "zhu1" to "猪", "zu1" to "租", "zhui4" to "坠", "zui4" to "最", "zhong3" to "肿", "zong3" to "总",
    "zhan4" to "站", "zan4" to "赞", "zhi2" to "直", "zhe2" to "哲", "ze2" to "则", "zhi3" to "纸",
    "zi3" to "子", "zhe3" to "者", "zhe4" to "这", "zhe1" to "遮", "zhu3" to "主", "zu3" to "组",
    "zhong1" to "钟", "zong1" to "宗", "zhou1" to "周", "zou1" to "邹", "zhai1" to "摘", "zai1" to "栽",
    "zhao4" to "照", "zao4" to "造", "zhuang4" to "撞", "zang4" to "葬",
    // c / ch
    "chi4" to "赤", "ci4" to "次", "chao3" to "吵", "cao3" to "草", "chun1" to "春", "cun1" to "村",
    "cheng2" to "成", "ceng2" to "层", "chi2" to "迟", "ci2" to "词", "cha1" to "插", "ca1" to "擦",
    "chu1" to "出", "cu1" to "粗", "chong2" to "虫", "cong2" to "从", "chi1" to "吃", "ci1" to "雌",
    "che1" to "车", "chi3" to "尺", "che3" to "扯", "che4" to "彻", "ce4" to "策", "chai2" to "柴",
    "cai2" to "才", "chu4" to "触", "cu4" to "醋",
    // r
    "ri4" to "日", "re4" to "热",
)

private val RETROFLEX_I = setOf("zhi", "chi", "shi", "ri", "zi", "ci", "si")

/** The look-alike of `base` for one contrast, or null when it has none. */
private fun swap(base: String, c: Contrast): String? = when (c) {
    Contrast.S_SH -> swapInitial(base, "s", "sh")
    Contrast.Z_ZH -> swapInitial(base, "z", "zh")
    Contrast.C_CH -> swapInitial(base, "c", "ch")
    Contrast.I_E -> when {
        base in RETROFLEX_I -> base.dropLast(1) + "e"
        base.endsWith("e") && base.dropLast(1) + "i" in RETROFLEX_I -> base.dropLast(1) + "i"
        else -> null
    }
}

private fun swapInitial(base: String, flat: String, curled: String): String? = when {
    base.startsWith(curled) -> flat + base.removePrefix(curled)
    base.startsWith(flat) -> curled + base.removePrefix(flat)
    else -> null
}

data class Rival(val base: String, val tone: Int, val char: String, val contrast: Contrast) {
    val pinyin: String get() = markSyllable(base, tone)
}

/** One syllable to judge: the engine chooses between the target and its look-alikes. */
data class Check(val index: Int, val targetChar: String, val rivals: List<Rival>)

/** The syllables of `word` that have a look-alike among `contrasts`. */
fun checksFor(word: ToneWord, contrasts: Set<Contrast>): List<Check> =
    word.syllables.mapIndexedNotNull { i, s ->
        if (s.tone !in 1..4) return@mapIndexedNotNull null // a neutral tone is too weak to judge
        val rivals = contrasts.mapNotNull { c ->
            val other = swap(s.base, c) ?: return@mapNotNull null
            REP["$other${s.tone}"]?.let { Rival(other, s.tone, it, c) }
        }
        if (rivals.isEmpty()) null else Check(i, REP["${s.base}${s.tone}"] ?: word.chars[i], rivals)
    }

/** The phrases the engine chooses between for `check`: the target first, then one per look-alike. */
fun optionsFor(word: ToneWord, check: Check): List<String> {
    fun with(ch: String) = word.chars.mapIndexed { i, c -> if (i == check.index) ch else c }.joinToString(" ")
    return listOf(with(check.targetChar)) + check.rivals.map { with(it.char) }
}

/**
 * Which option the engine's text is closest to: 0 is the target, 1.. a look-alike,
 * null when nothing clear was heard or two options tie.
 */
fun pickOption(heard: String, options: List<String>): Int? {
    val words = heard.split(' ').filter { it.isNotBlank() && it != "[unk]" }
    if (words.isEmpty()) return null
    val dist = options.map { editDistance(words, it.split(' ')) }
    val best = dist.min()
    return if (dist.count { it == best } == 1) dist.indexOf(best) else null
}

private fun editDistance(a: List<String>, b: List<String>): Int {
    var prev = IntArray(b.size + 1) { it }
    for (i in 1..a.size) {
        val cur = IntArray(b.size + 1)
        cur[0] = i
        for (j in 1..b.size) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        prev = cur
    }
    return prev[b.size]
}

/** Levels, easiest first. */
val SOUND_LEVELS = listOf("One sound", "Words", "Pair in one go", "Phrases")

/** `display` keeps the punctuation that [word] can't hold. */
data class SoundItem(val word: ToneWord, val level: Int, val display: String = word.hanzi)

private fun item(level: Int, hanzi: String, pinyin: String, gloss: String): SoundItem {
    val clean = hanzi.filterNot { it in "，,。？！ " }
    return SoundItem(toneWord("sound:$clean", clean, pinyin.replace(",", " "), gloss)!!, level, hanzi)
}

/** Ids ("sound:" + hanzi) are stored with results: never change a published one. */
val SOUND_ITEMS: List<SoundItem> = buildList {
    fun l(level: Int, vararg words: Triple<String, String, String>) = words.forEach { (h, p, g) -> add(item(level, h, p, g)) }
    fun t(h: String, p: String, g: String) = Triple(h, p, g)

    l(
        0,
        // s / sh
        t("书", "shū", "book"), t("苏", "sū", "Su; to revive"), t("树", "shù", "tree"), t("速", "sù", "speed"),
        t("山", "shān", "mountain"), t("三", "sān", "three"), t("是", "shì", "to be"), t("四", "sì", "four"),
        t("诗", "shī", "poem"), t("私", "sī", "private"), t("少", "shǎo", "few"), t("扫", "sǎo", "to sweep"),
        t("伞", "sǎn", "umbrella"), t("闪", "shǎn", "to flash"), t("森", "sēn", "forest"), t("深", "shēn", "deep"),
        t("岁", "suì", "years old"), t("睡", "shuì", "to sleep"), t("酸", "suān", "sour"), t("伤", "shāng", "to hurt"),
        t("桑", "sāng", "mulberry"), t("色", "sè", "colour"), t("社", "shè", "society"), t("收", "shōu", "to receive"),
        t("搜", "sōu", "to search"), t("说", "shuō", "to speak"), t("缩", "suō", "to shrink"), t("生", "shēng", "to be born"),
        t("赛", "sài", "race"), t("晒", "shài", "to sunbathe"), t("死", "sǐ", "to die"), t("使", "shǐ", "to make"),
        // z / zh
        t("知", "zhī", "to know"), t("资", "zī", "resources"), t("志", "zhì", "will"), t("字", "zì", "character"),
        t("走", "zǒu", "to walk"), t("找", "zhǎo", "to look for"), t("早", "zǎo", "early"), t("在", "zài", "at"),
        t("争", "zhēng", "to compete"), t("增", "zēng", "to increase"), t("猪", "zhū", "pig"), t("租", "zū", "to rent"),
        t("最", "zuì", "most"), t("总", "zǒng", "always"), t("站", "zhàn", "to stand"), t("赞", "zàn", "to praise"),
        t("纸", "zhǐ", "paper"), t("子", "zǐ", "child"), t("主", "zhǔ", "main"), t("组", "zǔ", "group"),
        t("钟", "zhōng", "clock"), t("宗", "zōng", "ancestor"), t("周", "zhōu", "week"),
        // c / ch
        t("吃", "chī", "to eat"), t("次", "cì", "time (occurrence)"), t("赤", "chì", "red"), t("吵", "chǎo", "noisy"),
        t("草", "cǎo", "grass"), t("春", "chūn", "spring"), t("村", "cūn", "village"), t("成", "chéng", "to become"),
        t("层", "céng", "layer"), t("迟", "chí", "late"), t("词", "cí", "word"), t("插", "chā", "to insert"),
        t("擦", "cā", "to wipe"), t("出", "chū", "to go out"), t("粗", "cū", "thick"), t("虫", "chóng", "insect"),
        t("从", "cóng", "from"), t("柴", "chái", "firewood"), t("才", "cái", "only then"), t("醋", "cù", "vinegar"),
        // -i / -e
        t("十", "shí", "ten"), t("蛇", "shé", "snake"), t("舍", "shě", "to give up"), t("直", "zhí", "straight"),
        t("哲", "zhé", "wise"), t("者", "zhě", "-er (person)"), t("这", "zhè", "this"), t("遮", "zhē", "to cover"),
        t("车", "chē", "car"), t("尺", "chǐ", "ruler"), t("扯", "chě", "to pull"), t("彻", "chè", "thorough"),
        t("策", "cè", "plan"), t("日", "rì", "sun; day"), t("热", "rè", "hot"),
    )
    l(
        1,
        t("诗人", "shī rén", "poet"), t("私人", "sī rén", "private"), t("老师", "lǎo shī", "teacher"),
        t("时间", "shí jiān", "time"), t("历史", "lì shǐ", "history"), t("公司", "gōng sī", "company"),
        t("思考", "sī kǎo", "to think"), t("颜色", "yán sè", "colour"), t("社会", "shè huì", "society"),
        t("速度", "sù dù", "speed"), t("宿舍", "sù shè", "dormitory"), t("算术", "suàn shù", "arithmetic"),
        t("近视", "jìn shì", "short-sighted"), t("近似", "jìn sì", "similar"), t("山脚", "shān jiǎo", "foot of a hill"),
        t("三角", "sān jiǎo", "triangle"), t("商业", "shāng yè", "business"), t("收集", "shōu jí", "to collect"),
        t("舌头", "shé tou", "tongue"), t("酸奶", "suān nǎi", "yoghurt"), t("睡觉", "shuì jiào", "to sleep"),
        t("支援", "zhī yuán", "to support"), t("资源", "zī yuán", "resources"), t("主力", "zhǔ lì", "main force"),
        t("阻力", "zǔ lì", "resistance"), t("照旧", "zhào jiù", "as before"), t("造就", "zào jiù", "to bring up"),
        t("摘花", "zhāi huā", "to pick flowers"), t("栽花", "zāi huā", "to plant flowers"), t("自己", "zì jǐ", "oneself"),
        t("纸条", "zhǐ tiáo", "slip of paper"), t("早饭", "zǎo fàn", "breakfast"), t("增加", "zēng jiā", "to increase"),
        t("赞成", "zàn chéng", "to agree"), t("总是", "zǒng shì", "always"), t("这里", "zhè lǐ", "here"),
        t("记者", "jì zhě", "journalist"), t("一直", "yì zhí", "all along"), t("中文", "zhōng wén", "Chinese"),
        t("推迟", "tuī chí", "to postpone"), t("推辞", "tuī cí", "to decline"), t("鱼翅", "yú chì", "shark fin"),
        t("鱼刺", "yú cì", "fish bone"), t("木柴", "mù chái", "firewood"), t("人才", "rén cái", "talent"),
        t("词典", "cí diǎn", "dictionary"), t("迟到", "chí dào", "to be late"), t("吃饭", "chī fàn", "to eat"),
        t("汽车", "qì chē", "car"), t("春天", "chūn tiān", "spring"), t("农村", "nóng cūn", "countryside"),
        t("成绩", "chéng jì", "results"), t("层次", "céng cì", "level"), t("出租", "chū zū", "to rent out"),
        t("从来", "cóng lái", "always"), t("彻底", "chè dǐ", "thorough"), t("政策", "zhèng cè", "policy"),
        t("日子", "rì zi", "days; life"), t("热情", "rè qíng", "warm-hearted"),
    )
    l(
        2,
        t("书苏", "shū sū", "book · Su"), t("是四", "shì sì", "is · four"), t("是社", "shì shè", "is · society"),
        t("十蛇", "shí shé", "ten · snake"), t("知资", "zhī zī", "know · resources"), t("纸者", "zhǐ zhě", "paper · -er"),
        t("吃车", "chī chē", "eat · car"), t("次赤", "cì chì", "time · red"), t("日热", "rì rè", "sun · hot"),
        t("诗人私人", "shī rén sī rén", "poet · private"), t("支援资源", "zhī yuán zī yuán", "support · resources"),
        t("推迟推辞", "tuī chí tuī cí", "postpone · decline"), t("近视近似", "jìn shì jìn sì", "short-sighted · similar"),
        t("主力阻力", "zhǔ lì zǔ lì", "main force · resistance"), t("鱼翅鱼刺", "yú chì yú cì", "shark fin · fish bone"),
        t("山脚三角", "shān jiǎo sān jiǎo", "foot of a hill · triangle"), t("照旧造就", "zhào jiù zào jiù", "as before · bring up"),
        t("摘花栽花", "zhāi huā zāi huā", "pick flowers · plant flowers"),
    )
    l(
        3,
        t("四是四，十是十", "sì shì sì, shí shì shí", "four is four, ten is ten"),
        t("十四是十四，四十是四十", "shí sì shì shí sì, sì shí shì sì shí", "fourteen is fourteen, forty is forty"),
        t("老师说十四", "lǎo shī shuō shí sì", "the teacher says fourteen"),
        t("这是什么字", "zhè shì shén me zì", "what character is this"),
        t("我是四川人", "wǒ shì sì chuān rén", "I'm from Sichuan"),
        t("司机师傅", "sī jī shī fu", "the driver"),
        t("早上找资料", "zǎo shang zhǎo zī liào", "look for material in the morning"),
        t("出租车在车站", "chū zū chē zài chē zhàn", "the taxi is at the station"),
        t("山上三棵树", "shān shàng sān kē shù", "three trees on the hill"),
        t("这次真的迟到了", "zhè cì zhēn de chí dào le", "this time I really was late"),
        t("知道就说知道", "zhī dao jiù shuō zhī dao", "if you know it, say you know it"),
        t("日出很热", "rì chū hěn rè", "the sunrise is hot"),
    )
}

/** What the learner should do when a sound came out as its look-alike. */
fun tipFor(target: String, heard: Rival): String = when (heard.contrast) {
    Contrast.S_SH, Contrast.Z_ZH, Contrast.C_CH ->
        if (heard.base.length < target.length) "It came out flat. Lift your tongue tip to the roof of your mouth, just past the bump behind your teeth, and leave space under the tongue."
        else "It came out curled. Drop your tongue tip down behind your lower teeth and keep it there."
    Contrast.I_E ->
        if (heard.base.endsWith("e")) "It opened into \"e\". Keep your tongue where the consonant was and only add voice: the mouth hardly moves, like a buzz."
        else "It stayed a buzz. After the consonant, drop your jaw and open into \"e\", like 饿 è."
}

/** One judged syllable of a try: `heard` is null when the target was heard, `unclear` when nothing clear was. */
data class SoundCheckRecord(val target: String, val tone: Int, val heard: String?, val unclear: Boolean, val contrasts: Set<Contrast>)

data class SoundAttempt(val itemId: String, val level: Int, val day: String, val checks: List<SoundCheckRecord>) {
    /** No look-alike heard, and at most a quarter of the syllables unclear (fast phrases blur a few). */
    val right: Boolean get() = checks.none { it.heard != null } && checks.count { it.unclear } * 4 <= checks.size
}

/** Right share per contrast over the last `last` judged syllables that tested it. */
fun contrastAccuracy(attempts: List<SoundAttempt>, last: Int = 40): Map<Contrast, Ratio> =
    Contrast.entries.associateWith { c ->
        val recs = attempts.flatMap { a -> a.checks.filter { c in it.contrasts && !it.unclear } }.takeLast(last)
        Ratio(recs.count { it.heard == null }, recs.size)
    }

/** The level to suggest next: up one once the last 15 tries at the current level are 80% right. */
fun readyForNext(attempts: List<SoundAttempt>, level: Int): Boolean {
    if (level >= SOUND_LEVELS.size - 1) return false
    val recent = attempts.filter { it.level == level }.takeLast(15)
    return recent.size >= 15 && recent.count { it.right } >= 12
}

object SoundCodec {
    /** day \t itemId \t level \t target:tone:heard:contrasts;… (heard "" = right, "?" = unclear) */
    fun encode(a: SoundAttempt): String =
        listOf(a.day, a.itemId, a.level.toString(), a.checks.joinToString(";") { r ->
            "${r.target}:${r.tone}:${if (r.unclear) "?" else r.heard ?: ""}:${r.contrasts.joinToString(",") { it.id }}"
        }).joinToString("\t")

    fun decode(line: String): SoundAttempt? = runCatching {
        val p = line.split('\t')
        val checks = p[3].split(';').filter { it.isNotEmpty() }.map { c ->
            val f = c.split(':')
            SoundCheckRecord(
                f[0], f[1].toInt(), f[2].takeIf { it.isNotEmpty() && it != "?" }, f[2] == "?",
                f[3].split(',').mapNotNull(Contrast::byId).toSet(),
            )
        }
        SoundAttempt(p[1], p[2].toInt(), p[0], checks)
    }.getOrNull()
}
