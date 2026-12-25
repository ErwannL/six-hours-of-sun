package com.erwannl.sixhours

import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.Material
import sixhours.Crop
import sixhours.Place

/** The models made by the scripts in models/. Each is loaded once, then copied wherever it is needed. */
class Models {
    private val originals = mutableMapOf<String, Entity>()

    /** A copy of [name], one garden metre still being one metre. */
    suspend fun make(name: String): Entity {
        val original =
            originals.getOrPut(name) { Entity.loadSuspend("asset://models/$name.glb") }
        return checkNotNull(original.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))) {
            "cannot copy $name"
        }
    }

    fun close() {
        originals.values.forEach { if (it.valid) it.destroy(true) }
        originals.clear()
    }
}

/** Houses are built from what each place has under its feet. */
val Place.house
    get() = "house_" + label.substringBefore(',').lowercase()

val Crop.model
    get() = name.lowercase()

/** This entity and everything under it. */
fun Entity.family(): List<Entity> = listOf(this) + getChildren().flatMap { it.family() }

fun Entity.shadows(casts: Boolean = true, receives: Boolean = true) = apply {
    family()
        .filter { it.components[ModelComponent::class.java] != null }
        .forEach { it.components.set(DynamicShadowComponent(casts, receives, false)) }
}

fun Entity.paint(material: Material) =
    family().forEach { part ->
        part.components[ModelComponent::class.java]?.let { it.materials[0] = material }
    }
