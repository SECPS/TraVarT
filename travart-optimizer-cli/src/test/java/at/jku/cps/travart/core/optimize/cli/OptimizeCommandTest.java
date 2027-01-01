/*******************************************************************************
 * This Source Code Form is subject to the terms of the Mozilla
 * Public License, v. 2.0. If a copy of the MPL was not distributed
 * with this file, You can obtain one at
 * https://mozilla.org/MPL/2.0/.
 *
 * Contributors:
 *    @author Kevin Feichtinger
 *
 * Copyright 2026 Karlsruhe Institute of Technology (KIT)
 * KASTEL - Dependability of Software-intensive Systems
 *******************************************************************************/
package at.jku.cps.travart.core.optimize.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.cli.TraVarTCommand;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Runs the command <code>optimize</code> on files. */
class OptimizeCommandTest {

    /** A and B exclude each other, and C can never be selected. */
    private static final String UVL = """
			features
			    Root
			        or
			            A
			            B
			        optional
			            C
			constraints
			    A => !B
			    !C
			""";

    @TempDir
    private Path folder;

    private Path source;

    private Path target;

    private final StringWriter out = new StringWriter();

    private final StringWriter errors = new StringWriter();

    @BeforeEach
    void createFolders() throws IOException {
        source = Files.createDirectory(folder.resolve("source"));
        target = folder.resolve("target");
    }

    private int optimize(Path from, Path to, String... options) {
        String[] arguments = Stream.concat(Stream.of("optimize", from.toString(), to.toString()), Stream.of(options))
                .toArray(String[]::new);
        return TraVarTCommand.createCommandLine()
                .setOut(new PrintWriter(out))
                .setErr(new PrintWriter(errors))
                .execute(arguments);
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(source.resolve(name), content);
    }

    private String read(String name) throws IOException {
        return Files.readString(target.resolve(name)).replaceAll("\\s+", " ").trim();
    }

    @Test
    void optimizesOneModel() throws IOException {
        assertEquals(0, optimize(write("m.uvl", UVL), target));
        assertEquals("features Root alternative A B", read("m.uvl"));
        assertEquals(
                "m.uvl: features 4 -> 3, constraints 2 -> 0", out.toString().trim());
        assertEquals(UVL, Files.readString(source.resolve("m.uvl")));
    }

    @ParameterizedTest
    @CsvSource({
        "CONSTRAINT, features Root alternative A B optional C constraints !C",
        "UNIT_OF_VARIABILITY, features Root or A B constraints A => !B"
    })
    void onlyDoesWhatTheStrategySays(String strategy, String expected) throws IOException {
        assertEquals(0, optimize(write("m.uvl", UVL), target, "--strategy", strategy));
        assertEquals(expected.replace(" ", ""), read("m.uvl").replaceAll("[ ()]", ""));
    }

    @Test
    void optimizesAllModelsOfAFolder() throws IOException {
        write("a.uvl", UVL);
        write("b.uvl", UVL);
        write("notes.txt", "no model");
        assertEquals(0, optimize(source, target));
        assertEquals(read("a.uvl"), read("b.uvl"));
        try (Stream<Path> files = Files.list(target)) {
            assertEquals(2, files.count());
        }
    }

    @Test
    void continuesAfterAModelThatCannotBeRead() throws IOException {
        write("a.uvl", "no model");
        write("b.uvl", UVL);
        assertEquals(1, optimize(source, target));
        assertTrue(errors.toString().startsWith("a.uvl was not optimized: "), errors.toString());
        assertEquals("features Root alternative A B", read("b.uvl"));
    }

    @Test
    void doesNotOverwriteTheModel() throws IOException {
        Path model = write("m.uvl", UVL);
        assertEquals(2, optimize(model, source));
        assertEquals(2, optimize(source, source));
        assertEquals(UVL, Files.readString(model));
    }

    @Test
    void missingModelIsReported() {
        assertEquals(2, optimize(source.resolve("x.uvl"), target));
        assertTrue(errors.toString().contains("does not exist"), errors.toString());
    }
}
