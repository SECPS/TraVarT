package at.jku.cps.travart.core.measurement;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Measures the time of all steps together, in microseconds. */
public class TransformationTimeMetric implements IMetric {

    private long total;

    @Override
    public String getId() {
        return "transformationTime";
    }

    @Override
    public void transformed(Integer sourceSize, Integer targetSize, long nanoseconds) {
        total += nanoseconds;
    }

    @Override
    public List<Long> getResults() {
        return List.of(TimeUnit.NANOSECONDS.toMicros(total));
    }
}
