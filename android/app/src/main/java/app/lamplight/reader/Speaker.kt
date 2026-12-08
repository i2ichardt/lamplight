package app.lamplight.reader

private val speechVerb = Regex("(?i)\\b(said|asked|whispered|called|replied|cried|shouted|murmured|answered|told|yelled|sighed)\\b")
private val femaleCue = Regex("(?i)\\b(she|her|hers|herself|woman|women|girl|girls|mother|mom|mrs|miss|ms|lady|ladies|daughter|wife|sister|aunt|queen)\\b")
private val maleCue = Regex("(?i)\\b(he|him|his|himself|man|men|boy|boys|father|dad|mr|sir|son|husband|brother|uncle|king)\\b")

/** Returns "amy" or "ryan" when the line says who is speaking, otherwise null. */
fun speakerPack(text: String, previous: String?): String? {
    val blob = listOfNotNull(previous, text).joinToString(" ")
    if (!speechVerb.containsMatchIn(blob)) return null
    val female = femaleCue.containsMatchIn(blob)
    val male = maleCue.containsMatchIn(blob)
    return when {
        female && !male -> "amy"
        male && !female -> "ryan"
        else -> null
    }
}
