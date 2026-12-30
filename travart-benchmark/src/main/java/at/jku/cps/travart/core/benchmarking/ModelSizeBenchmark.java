package at.jku.cps.travart.core.benchmarking;

import java.util.Arrays;
import java.util.List;

/**
 * Counts the elements before the first and after the last step, and the elements
 * that the transformers report as new. Transformers that report nothing have 0
 * new elements.
 */
public class ModelSizeBenchmark implements IBenchmark {

	private Integer initialSize;
	private int added;
	private Integer finalSize;
	private boolean started;

	@Override
	public String getId() {
		return "modelSize";
	}

	@Override
	public void elementAdded(String name) {
		added++;
	}

	@Override
	public void transformed(Integer sourceSize, Integer targetSize, long nanoseconds) {
		if (!started) {
			started = true;
			initialSize = sourceSize;
		}
		finalSize = targetSize;
	}

	@Override
	public List<Integer> getResults() {
		return Arrays.asList(initialSize, added, finalSize);
	}

	@Override
	public List<String> getResultsHeader() {
		return List.of("initialSize", "expectedDiff", "finalSize");
	}
}
