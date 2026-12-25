package com.erwannl.sixhours

import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ResourceLoadingException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import sixhours.Crop
import sixhours.Kind
import sixhours.Place
import sixhours.Thing

/** How long each step of something takes, in the log: a run on a headset then shows where the time goes. */
class Steps(private val what: String) {
    private val start = SystemClock.elapsedRealtime()
    private var last = start

    fun done(step: String) {
        val now = SystemClock.elapsedRealtime()
        Log.i("SixHours", "$what: $step, ${now - last} ms, ${now - start} ms in all")
        last = now
    }
}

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

    /** Whether something is on its way. What can wait, waits for it. */
    val busy
        get() = coming.isNotEmpty()

    /** A house that must stay, because the full-size garden shows it or is about to. */
    var inUse: String? = null

    val names
        get() = originals.keys.toList()

    fun has(wanted: Collection<String>) = originals.keys.containsAll(wanted)

    /** Loads side by side what is not here yet. A model that cannot be loaded is left out: the rules go on. */
    suspend fun fetch(wanted: Collection<String>) {
        start(wanted).awaitAll()
    }

    /** The same without waiting for it. What is asked for first is also ready first, more or less. */
    fun start(wanted: Collection<String>): List<Deferred<Unit>> =
        (wanted.toSet() - originals.keys)
            .map(::fileOf)
            .distinct()
            .map { file -> coming.getOrPut(file) { scope.async { load(file) } } }

    /** The same one by one, with a pause after each, for what may be wanted later. Never while [busy]. */
    suspend fun fetchQuietly(wanted: Collection<String>, busy: () -> Boolean) {
        for (name in wanted) {
            // Pictures are unpacked one after another, whoever asks: a hill now would hold up the garden itself.
            while (busy() || this.busy) delay(500)
            if (name in originals) continue
            fetch(listOf(name))
            delay(250)
        }
    }

    private suspend fun load(file: String) {
        try {
            if (file != PLANTS) {
                original(file)?.let { originals[file] = it }
                return
            }
            val all = original(file)
            PLANT_NAMES.forEach { name ->
                val plant = all?.entity?.part(name)
                if (plant != null) originals[name] = Original(plant, all.shared)
            }
            // Never without its plants: each of them has a file of its own too.
            for (name in PLANT_NAMES - originals.keys) original(name)?.let { originals[name] = it }
        } finally {
            coming.remove(file)
        }
    }

    private suspend fun original(file: String): Original? {
        val steps = Steps("model $file")
        return try {
            val entity = Entity.loadSuspend("asset://models/$file.glb")
            Original(entity, share(entity, file)).also { steps.done("loaded") }
        } catch (e: ResourceLoadingException) {
            Log.e("SixHours", "no model $file", e)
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
            Log.w("SixHours", "the parts of $name are not shared", e)
        }
        return shared.distinct()
    }

    /** Gives the memory of [name] back. Its copies must be gone, because they share its pictures. */
    fun forget(name: String) {
        if (name != inUse) originals.remove(name)?.close()
    }

    /** A copy of [name], one garden metre still being one metre. Nothing at all if it cannot be loaded. */
    suspend fun make(name: String): Entity = find(name) ?: Entity()

    /** The same for somebody who wants to know whether it is there. */
    suspend fun find(name: String): Entity? {
        fetch(listOf(name))
        val copy = originals[name]?.entity?.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))
        if (copy == null) Log.w("SixHours", "left out: $name")
        // One entity around a plant, as a file of its own has: whoever scales it does not undo what is in the file.
        return if (copy != null && fileOf(name) == PLANTS) Entity().apply { addChild(copy) } else copy
    }
}

/** All plants in one file, because they share one picture of leaves. tools/pack_plants.py makes it. */
private const val PLANTS = "plants"

internal val PLANT_NAMES = Crop.entries.flatMap { listOf(it.model, "${it.model}_sad") }

private fun fileOf(name: String) = if (name in PLANT_NAMES) PLANTS else name

/** Houses are built from what each place has under its feet. */
val Place.house
    get() = "house_" + style.name.lowercase()

val Crop.model
    get() = name.lowercase()

/** The files that make up [thing]. */
fun modelsOf(thing: Thing, place: Place) =
    when (thing.kind) {
        Kind.HOUSE -> listOf(place.house)
        Kind.BED -> thing.crop!!.model.let { listOf("bed", it, "${it}_sad") }
        else -> listOf(thing.kind.name.lowercase())
    }

/** This entity and everything under it. */
fun Entity.family(): List<Entity> = listOf(this) + getChildren().flatMap { it.family() }

fun Entity.shadows(casts: Boolean = true, receives: Boolean = true) = apply {
    family()
        .filter { it.components[ModelComponent::class.java] != null }
        .forEach { it.components.set(DynamicShadowComponent(casts, receives, false)) }
}

/** The part of a model called [name] that has a mesh: the file itself may carry the same name. */
fun Entity.part(name: String) =
    family().firstOrNull { it.getName() == name && it.components[ModelComponent::class.java] != null }

fun Entity.paint(material: Material) =
    family().forEach { part ->
        part.components[ModelComponent::class.java]?.let { it.materials[0] = material }
    }
