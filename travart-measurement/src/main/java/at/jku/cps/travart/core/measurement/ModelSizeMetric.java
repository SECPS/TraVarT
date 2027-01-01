package at.jku.cps.travart.core.measurement;

import java.util.Arrays;
import java.util.List;

/**
 * Counts the elements before the first and after the last step, and the elements
 * that the transformers report as new. The new elements stay empty if the
 * transformers report none.
 */
public class ModelSizeMetric implements IMetric {

    private Integer initialSize;
    private Integer added;
    private Integer finalSize;
    private boolean started;

    @Override
    public String getId() {
        return "modelSize";
    }

    @Override
    public void elementAdded(String name) {
        added = added == null ? 1 : added + 1;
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
