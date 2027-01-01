package at.jku.cps.travart.core.measurement;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;

/**
 * Writes one line for each model into a CSV file. If the file already exists,
 * the lines are added at its end.
 */
public class ResultsWriter implements AutoCloseable {

    public static final String FILE_NAME = "fileName";
    public static final String TARGET_TYPE = "targetType";
    public static final String RESULT = "result";
    public static final String DESERIALIZATION_TIME = "deserializationTime";

    private final List<String> columns = new ArrayList<>(List.of(FILE_NAME, TARGET_TYPE, RESULT, DESERIALIZATION_TIME));
    private final Set<List<String>> alreadyMeasured = new HashSet<>();
    private final CSVPrinter printer;

    /**
     * Opens the file.
     *
     * @throws IOException if the file cannot be read or written, or already has
     *                     other columns
     */
    public ResultsWriter(List<IMetric> metrics, Path file) throws IOException {
        metrics.forEach(m -> columns.addAll(m.getResultsHeader()));
        boolean isNew = Files.notExists(file) || Files.size(file) == 0;
        if (!isNew) {
            readMeasured(file);
        }
        CSVFormat format = CSVFormat.DEFAULT
                .builder()
                .setHeader(columns.toArray(String[]::new))
                .setSkipHeaderRecord(!isNew)
                .get();
        printer = new CSVPrinter(
                Files.newBufferedWriter(
                        file, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND),
                format);
    }

    private void readMeasured(Path file) throws IOException {
        CSVFormat format = CSVFormat.DEFAULT
                .builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .get();
        try (CSVParser lines = CSVParser.parse(file, StandardCharsets.UTF_8, format)) {
            if (!lines.getHeaderNames().equals(columns)) {
                throw new IOException("The file " + file + " has the columns " + lines.getHeaderNames()
                        + ", but the results have the columns " + columns + ". Please use another file.");
            }
            for (CSVRecord line : lines) {
                alreadyMeasured.add(List.of(line.get(FILE_NAME), line.get(TARGET_TYPE)));
            }
        }
    }

    /** Tells whether the file already had a line for this model when it was opened. */
    public boolean isMeasured(String fileName, String targetType) {
        return alreadyMeasured.contains(List.of(fileName, targetType));
    }

    /** Writes a line. Columns without a value stay empty. */
    public void write(Map<String, Object> values) throws IOException {
        if (!columns.containsAll(values.keySet())) {
            throw new IllegalArgumentException("Unknown column: " + values.keySet());
        }
        printer.printRecord(columns.stream().map(values::get).toList());
        printer.flush();
    }

    @Override
    public void close() throws IOException {
        printer.close();
    }
}
