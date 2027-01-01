package at.jku.cps.travart.core.measurement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.basic.UVL;
import at.jku.cps.travart.core.common.Format;
import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.common.IPlugin;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.io.UVLSerializer;
import at.jku.cps.travart.core.test.ListPlugin;
import de.vill.model.FeatureModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Measures in Java. */
class MeasurementTest {

    private static final String UVL_MODEL = """
			features
			    Root
			        optional
			            A
			            B
			""";

    private static FeatureModel uvl() throws NotSupportedVariabilityTypeException {
        return new UVL().getDeserializer().deserialize(UVL_MODEL, UVLSerializer.UVL_FORMAT);
    }

    /** Transforms the UVL model to the language of the plugin and back. */
    private static <T> void thereAndBack(Measurement there, Measurement back, IPlugin<T> plugin)
            throws NotSupportedVariabilityTypeException {
        T model = there.transform(plugin, uvl(), "m", STRATEGY.ONE_WAY);
        Format format = plugin.getSerializer().getFormat();
        assertEquals("A\nB\n", plugin.getSerializer().serialize(model), format.toString());
        back.transform(plugin, model, "m", STRATEGY.ONE_WAY);
    }

    private static List<Number> withoutTime(Measurement measurement) {
        Map<String, Number> results = measurement.getResults();
        assertTrue(results.remove("transformationTime").longValue() > 0);
        assertEquals(List.of("complexity", "initialSize", "expectedDiff", "finalSize"), List.copyOf(results.keySet()));
        return new ArrayList<>(results.values());
    }

    @Test
    void measuresBothDirections() throws NotSupportedVariabilityTypeException {
        Measurement there = new Measurement();
        Measurement back = new Measurement();
        thereAndBack(there, back, new ListPlugin());
        assertEquals(List.of(2, 3, 2, 2), withoutTime(there));
        List<Number> nothingReported = new ArrayList<>();
        nothingReported.add(null);
        nothingReported.add(2);
        nothingReported.add(null);
        nothingReported.add(3);
        assertEquals(nothingReported, withoutTime(back));
    }

    @Test
    void oneMeasurementCoversSeveralSteps() throws NotSupportedVariabilityTypeException {
        Measurement measurement = new Measurement();
        thereAndBack(measurement, measurement, new ListPlugin());
        assertEquals(List.of(2, 3, 2, 3), withoutTime(measurement));
    }

    @Test
    void onlySomeMetrics() throws NotSupportedVariabilityTypeException {
        Metrics metrics = new Metrics();
        assertEquals(List.of("complexity", "modelSize", "transformationTime"), metrics.names());
        assertNotSame(metrics.all().get(0), metrics.all().get(0));
        Measurement measurement = new Measurement(metrics.withNames(List.of("complexity")));
        measurement.transform(new ListPlugin(), uvl(), "m", STRATEGY.ONE_WAY);
        assertEquals(Map.of("complexity", 2), measurement.getResults());
        assertThrows(IllegalArgumentException.class, () -> metrics.withNames(List.of("time")));
    }

    /** 0 means that there was nothing to count, and empty that the plugin does not report it. */
    @Test
    void onlyReportedValuesAreWritten() {
        IMetric complexity = new TransformationComplexityMetric();
        assertEquals(Collections.singletonList(null), complexity.getResults());
        complexity.elementAdded("A");
        assertEquals(List.of(0), complexity.getResults());
        complexity.elementSplit("A");
        assertEquals(List.of(1), complexity.getResults());
    }
}
