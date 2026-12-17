package com.sajid.freefall.core

import java.text.Normalizer

/**
 * A phone's offline recogniser may write Hindi or Urdu script even for English words. This rewrites
 * the command words it knows into the Roman spelling the command parsers use. Unknown words are kept.
 */
object ScriptNormalizer {
    /** One word as heard ([raw]) and as the parsers read it ([roman]). */
    data class Word(val raw: String, val roman: String)

    private const val TABLE = """
open ओपन اوپن
kholo खोलो खोलें खोलिए کھولو کھولیں
khol खोल کھول
karo करो करें कीजिए کرو کریں
kar कर کر
do दो دو دیں दें
band बंद बन्द بند
chalu चालू چالو
on ऑन ओन آن
off ऑफ ऑफ़ آف
torch टॉर्च टार्च ٹارچ
flashlight फ्लैशलाइट
jalao जलाओ جلاؤ جلاو
bujhao बुझाओ بجھاؤ بجھاو
volume वॉल्यूम वोल्यूम والیوم
awaz आवाज़ आवाज آواز
kam कम کم
badhao बढ़ाओ بڑھاؤ بڑھاو
zyada ज़्यादा ज्यादा زیادہ
tez तेज़ तेज تیز
up अप اپ
down डाउन ڈاؤن
full फुल فل
mute म्यूट میوٹ
unmute अनम्यूट
percent परसेंट प्रतिशत فیصد پرسنٹ
brightness ब्राइटनेस برائٹنس
scroll स्क्रॉल स्क्रोल اسکرول سکرول
neeche नीचे نیچے
upar ऊपर उपर اوپر
wapas वापस वापिस واپس
peeche पीछे پیچھے
back बैक بیک
home होम ہوم
go गो گو
press प्रेस پریس
take टेक
turn टर्न
jao जाओ جاؤ جاو
screenshot स्क्रीनशॉट
screen स्क्रीन اسکرین سکرین
shot शॉट شاٹ
lo लो لو
le ले لے
ruko रुको روکو رکو
ruk रुक رک
bas बस بس
stop स्टॉप اسٹاپ سٹاپ
cancel कैंसल कैंसिल کینسل
confirm कन्फर्म कंफर्म کنفرم
pause पॉज़ पॉज پاز
play प्ले پلے
next नेक्स्ट نیکسٹ
agla अगला اگلا
pichla पिछला پچھلا
gaana गाना گانا
song सॉन्ग सांग
video वीडियो विडियो ویڈیو
music म्यूज़िक म्यूजिक میوزک
chalao चलाओ چلاؤ چلاو
timer टाइमर ٹائمر
alarm अलार्म الارم
minute मिनट منٹ
second सेकंड सेकेंड سیکنڈ
ghante घंटा घंटे گھنٹہ گھنٹے
lagao लगाओ لگاؤ لگاو
laga लगा لگا
set सेट سیٹ
ka का کا
ke के کے
ki की کی
ko को کو
baje बजे بجے
sade साढ़े साडे ساڑھے
subah सुबह صبح
shaam शाम شام
raat रात رات
dopahar दोपहर دوپہر
wi वाई وائی
fi फाई فائی
wifi वाईफाई वाइफाई
bluetooth ब्लूटूथ بلوٹوتھ
settings सेटिंग सेटिंग्स سیٹنگ سیٹنگز
display डिस्प्ले
sound साउंड ساؤنڈ
battery बैटरी بیٹری
type टाइप ٹائپ
likho लिखो लिखें لکھو لکھیں
likh लिख لکھ
dabao दबाओ دباؤ دباو
daba दबा دبا
tap टैप ٹیپ
click क्लिक کلک
button बटन بٹن
par पर پر
send सेंड سینڈ
time टाइम ٹائم
samay समय
waqt वक्त वक़्त وقت
hua हुआ ہوا
hai है ہے
hain हैं ہیں
kya क्या کیا
kitna कितना کتنا
kitne कितने کتنے
kitni कितनी کتنی
batao बताओ بتاؤ بتاو
date डेट ڈیٹ
tarikh तारीख तारीख़ تاریخ
aaj आज آج
din दिन دن
kaun कौन کون
sa सा سا
kisne किसने
kis किस کس
ne ने نے
banaya बनाया بنایا
tumhe तुम्हें تمہیں
tumko तुमको
aapko आपको
tum तुम تم
aap आप آپ
ho हो ہو
tumhara तुम्हारा تمہارا
aapka आपका
naam नाम نام
mode मोड موڈ
model मॉडल ماڈل
youtube यूट्यूब یوٹیوب
whatsapp व्हाट्सएप व्हाट्सऐप वॉट्सऐप
whats व्हाट्स वॉट्स واٹس
app ऐप एप ایپ
camera कैमरा کیمرہ کیمرا
gallery गैलरी گیلری
chrome क्रोम کروم
facebook फेसबुक
calculator कैलकुलेटर کیلکولیٹر
phone फोन फ़ोन فون
"""

    private fun nfc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)

    private val dictionary: Map<String, String> = TABLE.trim().lines().flatMap { line ->
        val parts = line.trim().split(' ')
        parts.drop(1).map { nfc(it) to parts.first() }
    }.toMap()

    private val numbers: Map<String, String> = listOf(
        "1 ek एक ایک", "2 do दो دو", "3 teen तीन تین", "4 char chaar चार چار", "5 paanch panch पांच पाँच پانچ",
        "6 chhe che छह छः چھ", "7 saat सात سات", "8 aath आठ آٹھ", "9 nau नौ نو", "10 das दस دس",
        "11 gyarah ग्यारह گیارہ", "12 barah baarah बारह بارہ", "15 pandrah पंद्रह پندرہ", "20 bees बीस بیس",
        "30 tees तीस تیس", "45 paintalis पैंतालीस", "50 pachas पचास پچاس",
    ).flatMap { line ->
        val parts = line.split(' ')
        parts.drop(1).map { nfc(it) to parts.first() }
    }.toMap()

    /** Number words are only numbers before these: "kar do" must not become "kar 2". */
    private val units = setOf("minute", "minutes", "second", "seconds", "baje", "percent", "ghante", "ghanta")

    private fun asciiDigits(s: String) = buildString {
        for (c in s) append(if (Character.isDigit(c)) Character.digit(c, 10).toString() else c.toString())
    }

    fun words(input: String): List<Word> {
        val split = nfc(input).split(Regex("\\s+")).flatMap { token ->
            val clean = CommandRouter.normalize(token)
            if (clean.isEmpty()) emptyList()
            else clean.split(' ').map { part -> (if (' ' in clean) part else token) to asciiDigits(part) }
        }
        return split.mapIndexed { i, (raw, clean) ->
            val next = split.getOrNull(i + 1)?.second?.let { dictionary[it] ?: it }
            val roman = (if (next in units) numbers[clean] else null) ?: dictionary[clean] ?: clean
            Word(raw, roman)
        }
    }

    fun toRoman(input: String): String = words(input).joinToString(" ") { it.roman }.replace("screen shot", "screenshot")
}
