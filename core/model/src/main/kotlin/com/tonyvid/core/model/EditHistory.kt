package com.tonyvid.core.model

/** Immutable undo/redo history. Each edit pushes a new state; [limit] caps how many undo steps are kept. */
class EditHistory<T> private constructor(
    private val past: List<T>,
    val present: T,
    private val future: List<T>,
    private val limit: Int,
) {
    constructor(initial: T, limit: Int = 100) : this(emptyList(), initial, emptyList(), limit)

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    fun push(state: T): EditHistory<T> {
        if (state == present) return this
        return EditHistory((past + present).takeLast(limit), state, emptyList(), limit)
    }

    fun undo(): EditHistory<T> =
        if (!canUndo) this else EditHistory(past.dropLast(1), past.last(), listOf(present) + future, limit)

    fun redo(): EditHistory<T> =
        if (!canRedo) this else EditHistory(past + present, future.first(), future.drop(1), limit)
}
