package at.jku.cps.travart.core.benchmarking.cli;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import at.jku.cps.travart.core.benchmarking.BenchmarkResultsWriter;
import at.jku.cps.travart.core.benchmarking.Benchmarks;
import at.jku.cps.travart.core.benchmarking.IBenchmark;
import at.jku.cps.travart.core.benchmarking.Measurement;
import at.jku.cps.travart.core.cli.ICommandExtension;
import at.jku.cps.travart.core.cli.TransformCommand;
import at.jku.cps.travart.core.cli.TransformationModel;
import at.jku.cps.travart.core.cli.TransformationResult;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

/**
 * The command <code>benchmark</code>: transforms models like the command
 * <code>transform</code>, and measures the transformations.
 */
@Command(name = "benchmark", version = "0.0.1", description = "Transforms the given variability artifacts like the command transform, and measures the transformations.")
public class BenchmarkCommand extends TransformCommand implements ICommandExtension {

	/** The names of all benchmarks for the help. */
	static class Names implements Iterable<String> {

		@Override
		public Iterator<String> iterator() {
			return new Benchmarks().names().iterator();
		}
	}

	@Spec
	private CommandSpec spec;

	@Option(names = {"-b",
			"--benchmark"}, split = ",", completionCandidates = Names.class, description = "What is measured (comma-separated): ${COMPLETION-CANDIDATES}. Everything if not given.")
	private List<String> selected;

	@Option(names = {"-wb",
			"--write-benchmarks"}, description = "CSV file for the results. If it exists, the results are added, and models that are already in it are skipped.")
	private Path resultsFile;

	@Option(names = {
			"--reverse-transformation"}, description = "Transforms the models back directly after the transformation, and measures only the way back.")
	private boolean reverseTransformation;

	private BenchmarkResultsWriter writer;

	// The values of the current model
	private Measurement measurement;
	private long deserializationTime;

	private List<IBenchmark> createBenchmarks() {
		return selected == null ? new Benchmarks().all() : new Benchmarks().withNames(selected);
	}

	@Override
	public Integer call() throws Exception {
		try {
			createBenchmarks();
		} catch (IllegalArgumentException e) {
			throw new ParameterException(spec.commandLine(), e.getMessage());
		}
		try {
			return super.call();
		} finally {
			if (writer != null) {
				writer.close();
			}
		}
	}

	@Override
	protected void start() throws IOException {
		if (resultsFile != null) {
			writer = new BenchmarkResultsWriter(createBenchmarks(), resultsFile);
		}
	}

	@Override
	protected boolean hasWayBack() {
		return reverseTransformation || super.hasWayBack();
	}

	@Override
	protected boolean isSkipped(Path file) {
		if (super.isSkipped(file)) {
			return true;
		}
		if (writer != null && writer.isMeasured(file.getFileName().toString(), getTargetType())) {
			System.out.println("The results already contain " + file.getFileName() + ", skipping...");
			return true;
		}
		return false;
	}

	@Override
	protected TransformationModel read(Path file) throws IOException, NotSupportedVariabilityTypeException {
		measurement = new Measurement(createBenchmarks());
		long start = System.nanoTime();
		TransformationModel model = super.read(file);
		deserializationTime = System.nanoTime() - start;
		return model;
	}

	@Override
	protected TransformationModel transform(TransformationModel model, TransformationModel.Language<?> language,
			String modelName, boolean intermediate) throws NotSupportedVariabilityTypeException {
		if (reverseTransformation && intermediate) {
			return super.transform(model, language, modelName, intermediate);
		}
		return measurement.measure(language.transformer(), model::size,
				() -> super.transform(model, language, modelName, intermediate), TransformationModel::size);
	}

	@Override
	protected void finish(Path file, TransformationResult result) throws IOException {
		Map<String, Object> values = new HashMap<>();
		values.put(BenchmarkResultsWriter.FILE_NAME, file.getFileName());
		values.put(BenchmarkResultsWriter.TARGET_TYPE, getTargetType());
		values.put(BenchmarkResultsWriter.RESULT, result);
		if (result == TransformationResult.SUCCESS) {
			values.put(BenchmarkResultsWriter.DESERIALIZATION_TIME, TimeUnit.NANOSECONDS.toMicros(deserializationTime));
			measurement.getResults().forEach((column, value) -> {
				values.put(column, value);
				System.out.println(file.getFileName() + ": " + column + " = " + (value == null ? "not reported" : value));
			});
		}
		if (writer != null) {
			writer.write(values);
		}
	}
}
