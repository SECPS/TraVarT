package at.jku.cps.travart.core.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import de.vill.main.UVLModelFactory;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UVLTextsTest {

    private static final String MODEL = """
			features
			    Car
			        optional
			            A {cost 3, active true}
			            B {cost 4}
			            Integer N
			constraints
			    A => B
			""";

    private static FeatureModel model() {
        return new UVLModelFactory().parse(MODEL);
    }

    private static List<String> constraints(final FeatureModel model) {
        return model.getConstraints().stream().map(Object::toString).toList();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "A",
                "Integer N",
                "Real Weight {cost 80}",
                "\"My feature\" {text 'x', nested {b 2}}",
                "\"String\"",
                "String \"5 G\"",
                "A cardinality [1..3]"
            })
    void featureIsWrittenAndRead(final String text) {
        final Feature feature = UVLTexts.readFeatures(List.of(text)).get(text);
        assertEquals(text, UVLTexts.writeFeature(feature));
    }

    @Test
    void featureIsWrittenWithoutFeaturesBelowAndConstraints() {
        final FeatureModel model = new UVLModelFactory()
                .parse(
                        "features\n\tCar\n\t\toptional\n\t\t\tB\n\t\t\tA {constraint B, cost 3}\n\t\t\t\tmandatory\n\t\t\t\t\tC\n");
        assertEquals("A {cost 3}", UVLTexts.writeFeature(model.getFeatureMap().get("A")));
    }

    /** One text that is not valid does not affect the others. */
    @Test
    void textsThatAreNotFeatures() {
        final Map<String, Feature> features =
                UVLTexts.readFeatures(List.of("A {cost 3}", "B {cost", "C D", "", "E", "E"));
        assertEquals(Set.of("A {cost 3}", "E"), features.keySet());
        assertEquals(Map.of(), UVLTexts.readFeatures(List.of()));
    }

    @Test
    void constraintsAreAdded() {
        final List<String> texts = List.of("A => sum(cost) < 6", "A.cost < B.cost", "A.active => N > 3");
        final FeatureModel result = UVLTexts.addConstraints(model(), texts);
        assertEquals(List.of("A => B", texts.get(0), texts.get(1), texts.get(2)), constraints(result));
        assertEquals(
                texts,
                result.getConstraints().stream()
                        .skip(1)
                        .map(UVLTexts::writeConstraint)
                        .toList());
    }

    /**
     * The feature, attribute or operand does not exist, or the constraint is
     * already there.
     */
    @Test
    void constraintsThatDoNotFit() {
        assertEquals(
                List.of("A => B", "N != 5"),
                constraints(UVLTexts.addConstraints(
                        model(),
                        List.of("X => A", "A.weight < 5", "sum(weight) < 5", "N != ", "A => B", "N != 5", ""))));
        final FeatureModel model = model();
        assertSame(model, UVLTexts.addConstraints(model, List.of("A => B", "X")));
    }
}
