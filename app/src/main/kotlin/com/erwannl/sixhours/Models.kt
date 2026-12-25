package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.ResourceLoadingException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import sixhours.Crop
import sixhours.Place

/** The models made by the scripts in models/. Each is loaded once, then copied wherever it is needed. */
class Models {
    private val originals = mutableMapOf<String, Entity>()

    val names
        get() = originals.keys.toList()

    /** Loads side by side what is not here yet. A model that cannot be loaded is left out: the rules go on. */
    suspend fun fetch(wanted: Collection<String>) = coroutineScope {
        (wanted.toSet() - originals.keys)
            .map { name ->
                async {
                    val loaded = load(name) ?: return@async
                    // Two may have asked for the same one at the same time.
                    if (name in originals) loaded.destroy(true) else originals[name] = loaded
                }
            }
            .awaitAll()
    }

    private suspend fun load(name: String) =
        try {
            Entity.loadSuspend("asset://models/$name.glb")
        } catch (e: ResourceLoadingException) {
            Log.e("SixHours", "no model $name", e)
            null
        }

    /** Gives the memory of [name] back. Its copies must be gone, because they share its pictures. */
    fun forget(name: String) {
        originals.remove(name)?.destroy(true)
    }

    /** A copy of [name], one garden metre still being one metre. Nothing at all if it cannot be loaded. */
    suspend fun make(name: String): Entity = find(name) ?: Entity()

    /** The same for somebody who wants to know whether it is there. */
    suspend fun find(name: String): Entity? {
        fetch(listOf(name))
        val copy = originals[name]?.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))
        if (copy == null) Log.w("SixHours", "left out: $name")
        return copy
    }

    fun close() {
        originals.values.forEach { if (it.valid) it.destroy(true) }
        originals.clear()
    }
}

/** Houses are built from what each place has under its feet. */
val Place.house
    get() = "house_" + style.name.lowercase()

val Crop.model
    get() = name.lowercase()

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
