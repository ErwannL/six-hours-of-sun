package sixhours

/** Who planned these gardens, and builds the small models of them that stand on the player's table. */
const val GARDENER = "Odile"

/**
 * A letter that comes with a garden. The letters are written over some years, always on the date of
 * their garden, and tell one story: read them in order before changing one.
 */
data class Letter(
    /** The title of the garden it comes with. */
    val garden: String,
    /** What fits on one sheet each. */
    val sheets: List<String>,
    /** What she writes back when the garden is solved. */
    val answer: String = "",
) {
    constructor(garden: String, text: String, answer: String) : this(garden, listOf(text), answer)
}

/** One for each of [LEVELS], in the same order. The first is short: its garden has a lesson of its own. */
val LETTERS =
    listOf(
        Letter(
            "Behind the house",
            "My father's tomatoes grow behind the house, and he picks four a year. Please move them. $GARDENER",
            "My father says the new place is wrong. He has stopped saying it loudly.",
        ),
        Letter(
            "North of here",
            "I plan gardens for other people now. I build each one small and send it to you, because you see what I miss. " +
                "In Edinburgh the tomatoes are brave and the ferns are burning. The sun stays low here, even at noon. " +
                "Find the ferns a long shadow.",
            "The ferns are happy. The owner says the same about herself, but only when asked.",
        ),
        Letter(
            "The shed in the way",
            "Home for a week. My father built this shed himself, so it is in the right place and everything else is wrong. " +
                "The beds stay, he says. The shed stays too, he says. Move it while he sleeps after lunch.",
            "He woke up, looked at the shed, and asked me who had moved the garden.",
        ),
        Letter(
            "Upside down",
            "In Melbourne I put the tomatoes south of the house, as I do at home. Here the noon sun is in the north, " +
                "so that is the shady side. I have done this job for twenty years. Please move them, and tell nobody.",
            "Thank you. I told the owner that it was a test.",
        ),
        Letter(
            "Company for the ferns",
            "My father grows ferns now. My mother liked them, he says, as if I had never met her. They stand in full sun, " +
                "next to his tomatoes, and he will not move either bed. The ferns need shade. He will not ask, so I am asking.",
            "He took his chair out to the ferns this evening. He says it is cooler there.",
        ),
        Letter(
            "Spring and summer",
            "I came for two days in April, and now it is June. The doctor uses short words. Lettuce is easier: " +
                "enough sun in April, not too much in June, and one place that is right for both. " +
                "I am looking for a place like that too.",
            "We ate the first lettuce at the kitchen table. He put too much salt on it.",
        ),
        Letter(
            "The shortest day",
            "It is the shortest day of the year, and my father has planted tomatoes. Outside. I explained the winter sun to him. " +
                "He said he knew about the sun. Give them all the light there is. The mint needs less, and never complains.",
            "No tomatoes, of course. But he sat beside them at noon, in the sun, in his good coat.",
        ),
        Letter(
            "One tree, two beds",
            "My father died in spring. People bring me soup. Now it is September, my neighbour's two beds of lettuce are burning, " +
                "and he has one tree. But a shadow moves all day, so one tree can visit both. " +
                "I am glad of a problem that has an answer.",
            "My neighbour paid me in lettuce. After all that soup, it was perfect.",
        ),
        Letter(
            "No shade at noon",
            "Christmas in Rio is in the middle of summer. I took this job because it was far away. At noon the sun is straight above, " +
                "and a wall has almost no shadow. The owner put a chair for me under the tree. I said I was working. Then I sat down.",
            "The ferns are cool, the sunflowers are hot, and I have finished a whole book.",
        ),
        Letter(
            "Both sides of the house",
            "In Quito the noon sun is north of the house in June and south of it in December. No side is the wrong side for ever. " +
                "I told my father so often that his tomatoes were on the wrong side. " +
                "\"There was room,\" he always said. Please help the ferns.",
            "I stayed from June to December, to be sure. The ferns were fine. So was I.",
        ),
        Letter(
            "The sun that never sets",
            "It is midnight in Tromsø, and outside I can still read my own handwriting. That is more than most people can. " +
                "The sun goes all the way round and looks behind everything. Find the ferns one dark corner. " +
                "Then I have no more excuses, and I go home.",
            "The ferns have their corner. I have a ticket to Toulon.",
        ),
        Letter(
            "Home for the winter",
            "The house is mine now. The strawberries, the lettuce and my mother's ferns must be happy in September, " +
                "and again in December. You know the sun by now. I have washed the kitchen window, " +
                "and I have seen something. First the garden, then I will tell you.",
            "It works, in both seasons. Now I have to tell you about the tomatoes.",
        ),
    )

/** Comes when every garden is solved, and goes with the garden that the player makes. */
val LAST_LETTER =
    Letter(
        OWN_TITLE,
        listOf(
            "The kitchen window looks north, behind the house. In her last summer my mother could not go out, " +
                "and she liked to see something red. So my father planted the tomatoes there, where she could see them.\n" +
                "He got four a year. Four was enough.\n" +
                "He knew about the sun. He always knew, and he let me explain it to him for twenty years.",
            "You were right to move them. In April I will plant a long row in the sun, " +
                "and one tomato behind the house. I will see it when I wash the dishes.\n" +
                "The next garden is yours. I send no plan, and there is nothing to solve. " +
                "Put everything where it grows best. Then put one thing where somebody will see it.",
        ),
    )

fun letterOf(level: Level) = LETTERS.find { it.garden == level.title }

/** Whether the player may read [letter]: it was read before, or its garden was solved before there were letters. */
fun Progress.has(letter: Letter) =
    letter.garden in letters || if (letter == LAST_LETTER) LEVELS.all { it.title in best } else letter.garden in best

/** All that the player may read, in the order of the story. */
val Progress.found
    get() = (LETTERS + LAST_LETTER).filter(::has)
