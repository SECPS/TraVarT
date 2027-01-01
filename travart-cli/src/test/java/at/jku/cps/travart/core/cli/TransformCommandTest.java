package at.jku.cps.travart.core.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.helpers.TraVarTPluginManager;
import at.jku.cps.travart.core.test.ListPlugin;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/**
 * Runs the transform command on files. The plugin is {@link ListPlugin}.
 */
class TransformCommandTest {

    private static final String LIST = "A\nB\n";

    private static final String UVL = """
			features
			    Root
			        optional
			            A
			            B
			""";

    @TempDir
    private Path folder;

    private Path source;

    private Path target;

    @BeforeAll
    static void findPlugin() {
        TraVarTPluginManager.startPlugins();
    }

    @BeforeEach
    void createFolders() throws IOException {
        source = Files.createDirectory(folder.resolve("source"));
        target = Files.createDirectory(folder.resolve("target"));
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(source.resolve(name), content);
    }

    private int transform(Path from, String sourceType, String targetType, String... options) {
        String[] arguments = Stream.concat(
                        Stream.of(
                                from.toString(),
                                target.toString(),
                                "--source-type",
                                sourceType,
                                "--target-type",
                                targetType),
                        Stream.of(options))
                .toArray(String[]::new);
        return new CommandLine(new TransformCommand()).execute(arguments);
    }

    private static List<String> filesIn(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(f -> f.getFileName().toString()).sorted().toList();
        }
    }

    /** Reads a file and leaves out the differences in white space. */
    private static List<String> words(Path file) throws IOException {
        return Files.readString(file)
                .lines()
                .map(String::strip)
                .filter(l -> !l.isEmpty())
                .toList();
    }

    @Test
    void pluginToUvl() throws IOException {
        assertEquals(0, transform(write("m.list", LIST), "List", "UVL"));
        assertEquals(List.of("features", "Root", "optional", "A", "B"), words(target.resolve("m.list.uvl")));
    }

    @Test
    void uvlToPlugin() throws IOException {
        assertEquals(0, transform(write("m.uvl", UVL), "UVL", "List"));
        assertEquals(LIST, Files.readString(target.resolve("m.uvl.list")));
    }

    @Test
    void inPlaceRoundtripEndsInSourceLanguage() throws IOException {
        assertEquals(
                0,
                transform(
                        write("m.list", LIST),
                        "List",
                        "UVL",
                        "--strategy",
                        "ROUNDTRIP",
                        "--inplace-roundtrip",
                        "--strict"));
        assertEquals(LIST, Files.readString(target.resolve("m.list.list")));
        assertEquals(
                0,
                transform(
                        write("m.uvl", UVL),
                        "UVL",
                        "List",
                        "--strategy",
                        "ROUNDTRIP",
                        "--inplace-roundtrip",
                        "--strict"));
        assertEquals(List.of("features", "Root", "optional", "A", "B"), words(target.resolve("m.uvl.uvl")));
    }

    @Test
    void noSerializeWritesNothing() throws IOException {
        assertEquals(0, transform(write("m.list", LIST), "List", "UVL", "--no-serialize", "--strict"));
        assertEquals(List.of(), filesIn(target));
    }

    @Test
    void brokenFileDoesNotStopTheFolder() throws IOException {
        write("broken.list", "?");
        write("m.list", LIST);
        assertEquals(0, transform(source, "List", "UVL"));
        assertEquals(List.of("m.list.uvl"), filesIn(target));
    }

    @Test
    void skippedFileDoesNotStopTheFolder() throws IOException {
        write("a.list", LIST);
        write("m.list", LIST + "C\n");
        Path blacklist = Files.writeString(folder.resolve("blacklist.txt"), "a.list\n");
        assertEquals(0, transform(source, "List", "UVL", "--blacklist-file", blacklist.toString(), "--strict"));
        assertEquals(List.of("m.list.uvl"), filesIn(target));
    }

    @Test
    void measuringIsNotPartOfThisModule() throws IOException {
        assertEquals(2, transform(write("m.list", LIST), "List", "UVL", "--metrics", "modelSize"));
        assertEquals(
                Set.of("transform", "plugin", "help"),
                TraVarTCommand.createCommandLine().getSubcommands().keySet());
    }

    @Test
    void logMessagesContainTheValues() throws IOException {
        List<String> messages = new ArrayList<>();
        AbstractAppender appender = new AbstractAppender("test", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        Logger logger = (Logger) LogManager.getLogger(TransformCommand.class);
        Level level = logger.getLevel();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        try {
            Path blacklist = Files.writeString(folder.resolve("blacklist.txt"), "other.list\n");
            assertEquals(0, transform(write("m.list", LIST), "List", "UVL", "--blacklist-file", blacklist.toString()));
            assertEquals(0, transform(write("m.uvl", UVL), "UVL", "List"));
            assertEquals(5, transform(source, "Unknown", "UVL"));
        } finally {
            logger.setLevel(level);
            logger.removeAppender(appender);
        }
        assertTrue(
                messages.containsAll(List.of(
                        "Reading blacklist file: " + folder.resolve("blacklist.txt"),
                        "Blacklisted 1 files!",
                        "Try to find plugin for type List...",
                        "Detected source type List...",
                        "Detected target type List...",
                        "#Features: 3",
                        "#Names: 2",
                        "Scheduled transformation order: [Transformer]",
                        "No matching plugin for given type = Unknown found.")),
                messages.toString());
        assertFalse(
                messages.stream().anyMatch(m -> m.contains("%s") || m.contains("%d") || m.contains("{}")),
                messages.toString());
    }
}
