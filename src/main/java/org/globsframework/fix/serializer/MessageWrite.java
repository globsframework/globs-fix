package org.globsframework.fix.serializer;

import org.globsframework.core.model.Glob;

/**
 * One message rendered on the wire, as globs-generate emits it : the fields of the Glob read straight out of
 * its own class and handed to the {@link FieldWrite}s, unrolled, in the dictionary's order.
 * <p>
 * This is the interface the generated class implements and {@link FieldWrite} is what it calls — both ours,
 * so the {@link WriteBuffer} travels as itself. Core only fixes the head of each method : the Glob here,
 * {@code isSet, isNull, value} on the function.
 */
public interface MessageWrite {

    void writeAt(Glob data, WriteBuffer out);
}
