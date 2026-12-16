package com.thenathe.joinery.shapes;

import java.util.List;

/** Finds a family from names alone, for slabs and walls whose block doesn't say what it is made of. */
public final class ShapeNames {
    private ShapeNames() {}

    /** "oak_slab" and "_slab" give "oak"; null when the name doesn't end that way. */
    public static String stem(String path, String suffix) {
        return path.endsWith(suffix) && path.length() > suffix.length()
                ? path.substring(0, path.length() - suffix.length()) : null;
    }

    /** Names the full block may have, the most specific first: "oak" may be oak_planks, "brick" is bricks. */
    public static List<String> baseCandidates(String stem) {
        return List.of(stem + "_planks", stem + "s", stem + "_block", stem);
    }
}
