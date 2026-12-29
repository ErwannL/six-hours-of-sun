package com.erwannl.sixhours

import android.content.res.AssetManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ResourceLoadingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import sixhours.Crop
import sixhours.Kind
import sixhours.Leaves
import sixhours.Place
import sixhours.Style
import sixhours.Thing
import sixhours.looks

/** How long each step of something takes, in the log: a run on a headset then shows where the time goes. */
class Steps(private val what: String, private val frames: Boolean = false) {
    private val start = SystemClock.elapsedRealtime()
    private var last = start

    fun done(step: String) {
        val now = SystemClock.elapsedRealtime()
        // Of the table and of the garden, whichever was held up for longer.
        val held = if (frames && FrameMeter.on) ", longest frame ${FrameMeter.takeLongest()} ms" else ""
        Log.i(LOG, "$what: $step, ${now - last} ms, ${now - start} ms in all$held")
        FrameMeter.lastStep = "$what: $step"
        last = now
    }
}

/**
 * Makes something away from the main thread that somebody has to close. Whoever leaves meanwhile still gets it, and it is
 * theirs to close. A single withContext would throw it away at its end: it looks once more whether its caller has gone.
 */
internal suspend fun <T> notLost(make: suspend () -> T): T = withContext(NonCancellable) { withContext(Dispatchers.IO) { make() } }

private val kept = mutableMapOf<String, Resource>()

/**
 * A shape or a picture that every table and every visit has in common. Each one made costs the main thread a moment,
 * and a table has dozens of them: so [make] runs once for each [name], and nobody closes it. Main thread only.
 */
@Suppress("UNCHECKED_CAST")
internal fun <T : Resource> kept(name: String, make: () -> T): T =
    kept[name]?.takeIf { it.valid } as T? ?: make().also {
        it.toGlobal()
        kept[name] = it
    }

/** The same if it is there, and nothing otherwise. */
@Suppress("UNCHECKED_CAST")
internal fun <T : Resource> keptAlready(name: String): T? = kept[name]?.takeIf { it.valid } as T?

/**
 * The models made by the scripts in models/. Each is loaded once for as long as the app runs, then copied
 * wherever it is needed: on the table, and in the full-size garden. Main thread only.
 */
class Models {
    /**
     * Its copies share the meshes and materials of [entity]. The SDK closes a resource when an entity that uses
     * it is destroyed, or when nothing in Kotlin holds it any more. So they are made global, and held here.
     */
    private class Original(val entity: Entity, val shared: List<Resource>) {
        fun close() {
            if (entity.valid) entity.destroy(true)
            shared.forEach { if (it.valid) it.close() }
        }
    }

    private val originals = mutableMapOf<String, Original>()

    /** What is being loaded now, for everybody who waits for it. It goes on when one of them leaves. */
    private val coming = mutableMapOf<String, Deferred<Unit>>()
    private val scope = MainScope()

    /** Where the pictures are that no model brings along. */
    var assets: AssetManager? = null

    /** Held by the one that is being loaded while memory is short, or soon may be. */
    private val oneByOne = Mutex()

    /** Something on the table must not stutter now: what nobody waits for comes later. */
    var hush = false

    /** Whether something is on its way. What can wait, waits for it. */
    val busy
        get() = coming.isNotEmpty()

    /** The houses that must stay: each full-size garden that is there, or on its way in or out, keeps its own. */
    private val inUse = mutableListOf<String>()

    fun keep(name: String) {
        inUse += name
    }

    fun release(name: String) {
        inUse -= name
    }

    val names
        get() = originals.keys.toList()

    fun has(wanted: Collection<String>) = originals.keys.containsAll(wanted)

    /** The file that is best for a table now: [name] itself if it is here, or else its twin with small pictures. */
    fun onTable(name: String) = if (name in originals) name else TWIN + name

    /** How many models came so far, for whoever waits for a better one. */
    var came by mutableIntStateOf(0)
        private set

    /** Loads side by side what is not here yet. A model that cannot be loaded is left out: the rules go on. */
    suspend fun fetch(wanted: Collection<String>) {
        start(wanted).awaitAll()
    }

    /** The same without waiting for it. What is asked for first is also ready first, more or less. */
    fun start(wanted: Collection<String>): List<Deferred<Unit>> =
        (wanted.toSet() - originals.keys)
            .distinct()
            .map { file -> coming.getOrPut(file) { scope.async { load(file) } } }

    /** The same one by one, with a pause after each, for what may be wanted later. Never while [busy]. */
    suspend fun fetchQuietly(wanted: Collection<String>, busy: () -> Boolean) {
        for (name in wanted) {
            // Pictures are unpacked one after another, whoever asks: a hill now would hold up the garden itself.
            while (name !in originals && (busy() || this.busy || hush)) delay(LOOKS_AGAIN)
            if (name in originals) continue
            fetch(listOf(name))
            delay(LOOKS_AGAIN)
        }
    }

    private suspend fun load(file: String) {
        try {
            // A model whose answer got lost is asked for again, rather than waited for without an end.
            val model =
                // Side by side their files and pictures are all there at once, before the first of them is done.
                if (Memory.short || Memory.justStarted) oneByOne.withLock { withTimeoutOrNull(LOST) { original(file) } }
                else withTimeoutOrNull(LOST) { original(file) }
            model?.let {
                originals[file] = it
                came++
            } ?: Log.w(LOG, "model $file did not come")
        } finally {
            coming.remove(file)
        }
    }

    private suspend fun original(file: String): Original? {
        val steps = Steps("model $file")
        return try {
            val entity = Entity.loadSuspend("asset://models/$file.glb")
            Original(entity, share(entity, file) + listOfNotNull(shadeWalls(entity, file, assets))).also { steps.done("loaded") }
        } catch (e: ResourceLoadingException) {
            Log.e(LOG, "no model $file", e)
            null
        } catch (e: UninitializedPropertyAccessException) {
            // Asked for before the engine is there. The table asks again.
            Log.w(LOG, "too early for model $file", e)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Whatever it was: a garden without its bench is still a garden, and an app that is closed is none.
            Log.e(LOG, "model $file is left out", e)
            null
        }
    }

    private fun share(entity: Entity, name: String): List<Resource> {
        val shared = mutableListOf<Resource>()
        try {
            for (part in entity.family()) {
                val model = part.components[ModelComponent::class.java] ?: continue
                shared += model.mesh
                for (i in 0 until model.materials.size) shared += model.materials[i]
            }
            shared.forEach { it.toGlobal() }
        } catch (e: Exception) {
            // It can still be shown. At worst its copies go when the first of them goes.
            Log.w(LOG, "the parts of $name are not shared", e)
        }
        return shared.distinct()
    }

    /** Gives the memory of [name] back. Its copies must be gone, because they share its pictures. */
    fun forget(name: String) {
        if (name !in inUse) originals.remove(name)?.close()
    }

    /** A copy of [name], one garden metre still being one metre. Nothing at all if it cannot be loaded. */
    suspend fun make(name: String): Entity = find(name) ?: Entity()

    /** The same for somebody who wants to know whether it is there. */
    suspend fun find(name: String): Entity? {
        fetch(listOf(name))
        // A twin may have gone just now, because the model itself has come.
        val copy = (originals[name] ?: originals[name.model])?.entity?.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))
        if (copy == null) Log.w(LOG, "left out: $name")
        return copy
    }
}

/** Where the twins are that models/table.py makes: the same shapes, with pictures as fine as the table shows them. */
private const val TWIN = "table/"

/** Whether this is such a twin. */
val String.isTwin
    get() = startsWith(TWIN)

/** The model that this file shows, whether it is the twin or not. */
val String.model
    get() = removePrefix(TWIN)

/** The pause between two models that nobody waits for, in milliseconds. */
private const val LOOKS_AGAIN = 150L

/** After so long without an answer a model is asked for again, in milliseconds. */
private const val LOST = 40_000L

/** Every one of them. */
val HOUSES = Style.entries.map { "house_" + it.name.lowercase() }

/** Houses are built from what each place has under its feet. */
val Place.house
    get() = "house_" + style.name.lowercase()

/** The country around it. */
val Place.country
    get() = LAND + land.name.lowercase()

private const val LAND = "land_"

/** Of all the countries only the one of [place] stays, and what a garden still shows. */
fun Models.leaveOthers(place: Place) = names.filter { it.startsWith(LAND) && it != place.country }.forEach(::forget).also { leaveOtherLife(place) }

/** None of them stays: for when there is no memory left. What a garden still shows keeps its own. */
fun Models.leaveNoLand() = names.filter { it.startsWith(LAND) }.forEach(::forget)

val Crop.model
    get() = name.lowercase()

/** The file that shows it with this [look]. Most crops only know one way to fare badly. */
fun Crop.modelOf(look: Leaves) = model + if (look == Leaves.WELL) "" else if (look == Leaves.DRY && Leaves.PALE in looks) "_dry" else "_sad"

/** The files that make up [thing]. Of a bed only what it shows first, if its [look] is known. */
fun modelsOf(thing: Thing, place: Place, look: Leaves? = null) =
    when (thing.kind) {
        Kind.HOUSE -> listOf(place.house)
        Kind.BED -> listOf("bed") + (look?.let(::listOf) ?: thing.crop!!.looks).map(thing.crop!!::modelOf)
        else -> listOf(thing.kind.name.lowercase())
    }

/**
 * The models of a whole garden, as it looks to somebody who stands in it. The country first: the way in only waits for
 * that, because the things stand on the table already.
 */
fun List<Thing>.atFullSize(place: Place) = listOf(place.country, place.border) + flatMap { modelsOf(it, place) }.distinct()

/** This entity and everything under it. */
fun Entity.family(): List<Entity> = listOf(this) + getChildren().flatMap { it.family() }

fun Entity.shadows(casts: Boolean = true, receives: Boolean = true) = apply {
    family()
        .filter { it.components[ModelComponent::class.java] != null }
        .forEach {
            // The shade on a wall is no thing: it would throw a shadow on the wall behind it.
            val thing = it.getName() != WALL_SHADE
            it.components.set(DynamicShadowComponent(casts && thing, receives && thing, false))
        }
}

/** The part of a model called [name] that has a mesh: the file itself may carry the same name. */
fun Entity.part(name: String) =
    family().firstOrNull { it.getName() == name && it.components[ModelComponent::class.java] != null }

fun Entity.paint(material: Material) =
    family().forEach { part ->
        part.components[ModelComponent::class.java]?.let { it.materials[0] = material }
    }
