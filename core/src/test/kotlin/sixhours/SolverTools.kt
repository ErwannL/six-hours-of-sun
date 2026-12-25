package sixhours

import java.util.concurrent.atomic.AtomicIntegerArray
import java.util.stream.IntStream
import kotlin.random.Random

/** How many ways there are to solve a level, counted on the 0.25 m grid. */
class Ways(val inOneMove: Int, val inTwoMoves: Int, val perMille: Double)

/**
 * Tries every garden that is one or two moves away from the start, and [gardens] random ones.
 * One move is a drag or a turn, so turning a thing and dragging it are two.
 */
fun ways(level: Level, gardens: Int = 100_000): Ways {
    val solver = Solver(level)
    val start = solver.layout(level.garden)
    val first = solver.steps(start).toList()
    val inOne = first.count { it.moves == 1 && it.missed == 0.0 }
    // Turned and dragged: two moves on the same thing.
    val found = AtomicIntegerArray(2)
    found.addAndGet(0, first.count { it.moves == 2 && it.missed == 0.0 })
    val once = first.filter { it.moves == 1 }
    val workers = 4
    IntStream.range(0, workers).parallel().forEach { worker ->
        val own = Solver(level)
        for (i in once.indices) {
            if (i % workers != worker) continue
            val step = once[i]
            val layout = own.after(start, step)
            for (thing in own.movable) {
                if (thing == step.thing) continue
                for (turned in listOf(false, true)) {
                    // Each pair of things once, but a thing may have to wait until the other one has gone.
                    found.addAndGet(
                        0,
                        own.steps(layout, thing, turned).count {
                            it.moves == 1 && it.missed == 0.0 &&
                                (thing > step.thing || !own.free(own.after(start, it), thing))
                        },
                    )
                }
            }
        }
    }
    val random = Random(7)
    var legal = 0
    var solved = 0
    repeat(gardens) {
        val layout = solver.anyLayout(random) ?: return@repeat
        legal++
        if (solver.judge(layout).missed == 0.0) solved++
    }
    return Ways(inOne, found[0], solved * 1000.0 / legal)
}

/** The garden after somebody has done what [hint] says. */
fun Garden.follow(hint: Hint) =
    Garden(things.map { if (it.id == hint.thingId) it.copy(x = hint.x, z = hint.z, turned = hint.turned) else it })
