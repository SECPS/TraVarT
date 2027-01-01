package at.jku.cps.travart.core.measurement.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.cli.TraVarTCommand;
import at.jku.cps.travart.core.helpers.TraVarTPluginManager;
import at.jku.cps.travart.core.test.ListPlugin;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

/**
 * Runs the command <code>measure</code> on files. The plugin is
 * {@link ListPlugin}: it reports every name as a new element, and the root as
 * split and as an element with an additional constraint.
 */
class MeasureCommandTest {

    private static final String HEADER =
            "fileName,targetType,result,deserializationTime,complexity,initialSize,expectedDiff,finalSize,transformationTime";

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

    private Path results;

    private final StringWriter errors = new StringWriter();

    @BeforeAll
    static void findPlugin() {
        TraVarTPluginManager.startPlugins();
    }

    @BeforeEach
    void createFolders() throws IOException {
        source = Files.createDirectory(folder.resolve("source"));
        target = Files.createDirectory(folder.resolve("target"));
        results = folder.resolve("results.csv");
    }

    @AfterEach
    void resetPlugin() {
        ListPlugin.countingTime = 0;
        ListPlugin.hasStatistics = true;
    }

    private void write(String name, String content) throws IOException {
        Files.writeString(source.resolve(name), content);
    }

    private int measure(String sourceType, String targetType, String... options) {
        String[] arguments = Stream.concat(
                        Stream.of(
                                "measure",
                                source.toString(),
                                target.toString(),
                                "-st",
                                sourceType,
                                "-tt",
                                targetType,
                                "-wr",
                                results.toString()),
                        Stream.of(options))
                .toArray(String[]::new);
        return TraVarTCommand.createCommandLine()
                .setErr(new PrintWriter(errors))
                .execute(arguments);
    }

    /** Returns the lines of the results file, with "T" for every measured time. */
    private List<String> results() throws IOException {
        return Files.readAllLines(results).stream()
                .map(l -> l.replaceAll("SUCCESS,\\d+,(.*),\\d+$", "SUCCESS,T,$1,T"))
                .toList();
    }

    @Test
    void measuresEverythingByDefault() throws IOException {
        write("m.uvl", UVL);
        assertEquals(0, measure("UVL", "List"));
        assertEquals(List.of(HEADER, "m.uvl,List,SUCCESS,T,2,3,2,2,T"), results());
        assertEquals("A\nB\n", Files.readString(target.resolve("m.uvl.list")));
    }

    @Test
    void measuresOnlySelected() throws IOException {
        write("m.uvl", UVL);
        assertEquals(0, measure("UVL", "List", "--metrics=modelSize,complexity"));
        String line = Files.readAllLines(results).get(1);
        assertEquals(
                "fileName,targetType,result,deserializationTime,complexity,initialSize,expectedDiff,finalSize",
                Files.readAllLines(results).get(0));
        assertTrue(line.matches("m.uvl,List,SUCCESS,\\d+,2,3,2,2"), line);
    }

    @Test
    void unknownMetricIsReported() throws IOException {
        write("m.uvl", UVL);
        assertEquals(2, measure("UVL", "List", "--metrics=modelsize"));
        assertTrue(
                errors.toString().contains("There are: complexity, modelSize, transformationTime"), errors.toString());
        assertTrue(Files.notExists(results));
    }

    @Test
    void helpShowsTheNames() {
        StringWriter out = new StringWriter();
        CommandLine commandLine = TraVarTCommand.createCommandLine().setOut(new PrintWriter(out));
        assertEquals(0, commandLine.execute("help", "measure"));
        String help = out.toString().replaceAll("\\s+", " ");
        assertTrue(help.contains("complexity, modelSize, transformationTime"), help);
        assertTrue(help.contains("--verbose"), help);
    }

    @Test
    void measuredModelsAreSkipped() throws IOException {
        write("a.uvl", UVL);
        assertEquals(0, measure("UVL", "List"));
        String first = Files.readAllLines(results).get(1);
        write("b.uvl", UVL + "            C\n");
        assertEquals(0, measure("UVL", "List", "--strict"));
        assertEquals(List.of(HEADER, "a.uvl,List,SUCCESS,T,2,3,2,2,T", "b.uvl,List,SUCCESS,T,2,4,3,3,T"), results());
        assertEquals(first, Files.readAllLines(results).get(1));
    }

    @Test
    void otherColumnsAreNotMixed() throws IOException {
        write("m.uvl", UVL);
        assertEquals(0, measure("UVL", "List", "--metrics=modelSize"));
        List<String> before = Files.readAllLines(results);
        assertEquals(1, measure("UVL", "List"));
        assertEquals(before, Files.readAllLines(results));
    }

    @Test
    void failedModelHasALine() throws IOException {
        write("broken.list", "?");
        write("m.list", "A\nB\n");
        assertEquals(0, measure("List", "UVL"));
        assertEquals(
                List.of(HEADER, "broken.list,UVL,FAILED_DESERIALIZATION,,,,,,", "m.list,UVL,SUCCESS,T,,2,,3,T"),
                results());
    }

    @Test
    void reverseTransformationMeasuresOnlyTheWayBack() throws IOException {
        write("m.uvl", UVL);
        assertEquals(0, measure("UVL", "List", "--reverse-transformation"));
        assertEquals(List.of(HEADER, "m.uvl,List,SUCCESS,T,,2,,3,T"), results());
    }

    @Test
    void roundtripMeasuresBothSteps() throws IOException {
        write("m.uvl", UVL);
        assertEquals(0, measure("UVL", "List", "--strategy=ROUNDTRIP", "--inplace-roundtrip"));
        assertEquals(List.of(HEADER, "m.uvl,List,SUCCESS,T,2,3,2,3,T"), results());
    }

    @Test
    void sizeIsEmptyWithoutStatistics() throws IOException {
        write("m.uvl", UVL);
        ListPlugin.hasStatistics = false;
        assertEquals(0, measure("UVL", "List"));
        assertEquals(List.of(HEADER, "m.uvl,List,SUCCESS,T,2,3,2,,T"), results());
    }

    @Test
    void countingIsNotPartOfTheTime() throws IOException {
        write("m.list", "A\nB\n");
        ListPlugin.countingTime = 1500;
        assertEquals(0, measure("List", "UVL", "--metrics=transformationTime"));
        String line = Files.readAllLines(results).get(1);
        long time = Long.parseLong(line.substring(line.lastIndexOf(',') + 1));
        assertTrue(time < 1_500_000, line);
    }
}
