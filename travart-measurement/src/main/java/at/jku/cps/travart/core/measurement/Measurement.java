package at.jku.cps.travart.core.measurement;

import at.jku.cps.travart.core.FeatureModelStatistics;
import at.jku.cps.travart.core.common.IModelTransformer;
import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.common.IObservableTransformer;
import at.jku.cps.travart.core.common.IPlugin;
import at.jku.cps.travart.core.common.ITransformationObserver;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import de.vill.model.FeatureModel;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Measures the transformation of one model. If the model is transformed in
 * several steps, for example from Kconfig to UVL and from UVL to DOPLER, the
 * same object measures all of them together. Every other model needs a new
 * object.
 */
public class Measurement {

    /**
     * A transformation of which only the result is known.
     *
     * @param <T> the type of the result
     */
    @FunctionalInterface
    public interface Transformation<T> {
        T run() throws NotSupportedVariabilityTypeException;
    }

    private final List<IMetric> metrics;

    /** Measures everything. */
    public Measurement() {
        this(new Metrics().all());
    }

    /** Measures only the given metrics. */
    public Measurement(List<IMetric> metrics) {
        this.metrics = List.copyOf(metrics);
    }

    /** Transforms a UVL model to the language of the plugin. */
    public <T> T transform(IPlugin<T> plugin, FeatureModel model, String modelName, STRATEGY strategy)
            throws NotSupportedVariabilityTypeException {
        IModelTransformer<T> transformer = plugin.getTransformer();
        return measure(
                transformer,
                () -> sizeOf(model),
                () -> transformer.transform(model, modelName, strategy, false),
                result -> sizeOf(plugin, result));
    }

    /** Transforms a model in the language of the plugin to UVL. */
    public <T> FeatureModel transform(IPlugin<T> plugin, T model, String modelName, STRATEGY strategy)
            throws NotSupportedVariabilityTypeException {
        IModelTransformer<T> transformer = plugin.getTransformer();
        return measure(
                transformer,
                () -> sizeOf(plugin, model),
                () -> transformer.transform(model, modelName, strategy, false),
                this::sizeOf);
    }

    /**
     * Measures any transformation.
     *
     * @param transformer    the transformer that is used. It is asked to report what
     *                       it does, if it can
     * @param sourceSize     counts the elements of the source, or returns null
     * @param transformation the part of which the time is measured
     * @param targetSize     counts the elements of the result, or returns null
     */
    public <T> T measure(
            IModelTransformer<?> transformer,
            Supplier<Integer> sourceSize,
            Transformation<T> transformation,
            Function<T, Integer> targetSize)
            throws NotSupportedVariabilityTypeException {
        IObservableTransformer observable = transformer instanceof IObservableTransformer o ? o : null;
        if (observable != null) {
            observable.setObserver(new Observers(metrics));
        }
        try {
            // Counting is not part of the measured time
            Integer before = sourceSize.get();
            long start = System.nanoTime();
            T result = transformation.run();
            long time = System.nanoTime() - start;
            Integer after = targetSize.apply(result);
            metrics.forEach(m -> m.transformed(before, after, time));
            return result;
        } finally {
            if (observable != null) {
                observable.setObserver(null);
            }
        }
    }

    /**
     * Returns the results with their names, in a fixed order. A value is null if the
     * plugin does not report it.
     */
    public Map<String, Number> getResults() {
        Map<String, Number> results = new LinkedHashMap<>();
        for (IMetric metric : metrics) {
            for (int i = 0; i < metric.getResultsHeader().size(); i++) {
                results.put(
                        metric.getResultsHeader().get(i), metric.getResults().get(i));
            }
        }
        return results;
    }

    private Integer sizeOf(FeatureModel model) {
        return new FeatureModelStatistics().getVariabilityElementsCount(model);
    }

    private <T> Integer sizeOf(IPlugin<T> plugin, T model) {
        try {
            return plugin.getStatistics().getVariabilityElementsCount(model);
        } catch (UnsupportedOperationException e) {
            // The plugin has no statistics
            return null;
        }
    }

    /** Passes everything on to all metrics. */
    private record Observers(List<IMetric> metrics) implements ITransformationObserver {

        @Override
        public void elementAdded(String name) {
            metrics.forEach(m -> m.elementAdded(name));
        }

        @Override
        public void elementSplit(String name) {
            metrics.forEach(m -> m.elementSplit(name));
        }

        @Override
        public void constraintAdded(String name) {
            metrics.forEach(m -> m.constraintAdded(name));
        }
    }
}
