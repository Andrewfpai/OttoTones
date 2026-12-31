package com.ottohsk.tones.core

/**
 * The built-in words, the same as OttoHSK's Tones page. Ids ("tone:" + hanzi)
 * are stored with results: never change a published one.
 */
private fun w(hanzi: String, pinyin: String, gloss: String) = toneWord("tone:$hanzi", hanzi, pinyin, gloss)!!

/** One well-known word for each two-syllable tone pattern: learn each as the model for its pattern. */
val PAIR_WORDS: List<ToneWord> = listOf(
    w("飞机", "fēi jī", "airplane"),
    w("中国", "zhōng guó", "China"),
    w("经理", "jīng lǐ", "manager"),
    w("音乐", "yīn yuè", "music"),
    w("桌子", "zhuō zi", "table"),
    w("明天", "míng tiān", "tomorrow"),
    w("学习", "xué xí", "to study"),
    w("苹果", "píng guǒ", "apple"),
    w("学校", "xué xiào", "school"),
    w("朋友", "péng you", "friend"),
    w("老师", "lǎo shī", "teacher"),
    w("有名", "yǒu míng", "famous"),
    w("你好", "nǐ hǎo", "hello"),
    w("考试", "kǎo shì", "exam"),
    w("喜欢", "xǐ huan", "to like"),
    w("汽车", "qì chē", "car"),
    w("问题", "wèn tí", "question"),
    w("电脑", "diàn nǎo", "computer"),
    w("再见", "zài jiàn", "goodbye"),
    w("谢谢", "xiè xie", "thanks"),
)

/** Four tones on the same syllable: hear and say each tone alone. */
val SINGLE_WORDS: List<ToneWord> = listOf(
    w("妈", "mā", "mother"), w("麻", "má", "hemp; numb"), w("马", "mǎ", "horse"), w("骂", "mà", "to scold"),
    w("八", "bā", "eight"), w("拔", "bá", "to pull out"), w("把", "bǎ", "to hold"), w("爸", "bà", "dad"),
    w("衣", "yī", "clothes"), w("姨", "yí", "aunt"), w("椅", "yǐ", "chair"), w("意", "yì", "meaning"),
    w("书", "shū", "book"), w("熟", "shú", "ripe; familiar"), w("鼠", "shǔ", "mouse"), w("树", "shù", "tree"),
)

val ALL_WORDS: List<ToneWord> = PAIR_WORDS + SINGLE_WORDS

/** Every word the hearing check can play: the practice words plus [MORE_WORDS]. */
val HEARING_WORDS: List<ToneWord> = (ALL_WORDS + MORE_WORDS).distinctBy { it.id }
private val BY_ID = HEARING_WORDS.associateBy { it.id }
fun wordById(id: String): ToneWord? = BY_ID[id]

/** The test: every tone pair once, the 20 model words, in an order fixed by `seed`. */
fun testWords(seed: Long): List<ToneWord> = PAIR_WORDS.shuffled(java.util.Random(seed))
