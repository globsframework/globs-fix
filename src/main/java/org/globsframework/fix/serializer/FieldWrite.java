package org.globsframework.fix.serializer;

import org.globsframework.core.model.Glob;

/**
 * How one field of a message is rendered on the wire — through either of the two ways
 * {@link MessageFieldWrite} has of running it, over one rendering:
 * <ul>
 * <li>{@link #call} is the caller SPI : the value arrives already read from the Glob, by the emitted code,
 * at a call site that sees this class alone;</li>
 * <li>{@link #writeAt} is the loop : the writer reads the value itself, through the typed accessor it holds.
 * That read stays <em>inside</em> the writer on purpose. Hoisting it into the loop next to the dispatch —
 * over {@code GlobGetAccessor.getValue} — turns one call site per writer class into one for all of them,
 * and measured −27 % on write.</li>
 * </ul>
 * The value is an Object — the one argument of the caller SPI that is, being the one whose type changes from
 * one field to the next — so {@code call} casts : that is what pays for a caller unrolling these into one
 * monomorphic call site per field, and it folds away once inlined there. Everything else is ours :
 * {@link MessageWrite} is what the emitted class implements and this is what it calls, so the WriteBuffer
 * travels as itself where it used to be an {@code Object} context with a {@code Void} next to it.
 * <p>
 * {@code isSet} is not used by any of them — a FIX field is written when it has a value and skipped when it
 * has none, which is {@code isNull}.
 */
public interface FieldWrite {

    /** The caller SPI : the value has already been read off the Glob by the emitted code. */
    void call(boolean isSet, boolean isNull, Object value, WriteBuffer out);

    void writeAt(WriteBuffer out, Glob data);
}
