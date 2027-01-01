/*******************************************************************************
 * This Source Code Form is subject to the terms of the Mozilla
 * Public License, v. 2.0. If a copy of the MPL was not distributed
 * with this file, You can obtain one at
 * https://mozilla.org/MPL/2.0/.
 *
 * Contributors:
 *    @author Kevin Feichtinger
 *
 * Copyright 2026 Karlsruhe Institute of Technology (KIT)
 * KASTEL - Dependability of Software-intensive Systems
 *******************************************************************************/
package at.jku.cps.travart.core.optimize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.common.IModelOptimizer.STRATEGY;
import at.jku.cps.travart.core.helpers.TraVarTUtils;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import de.vill.model.Group;
import de.vill.model.constraint.AndConstraint;
import de.vill.model.constraint.Constraint;
import de.vill.model.constraint.ImplicationConstraint;
import de.vill.model.constraint.LiteralConstraint;
import de.vill.model.constraint.NotConstraint;
import de.vill.model.constraint.OrConstraint;
import de.vill.model.constraint.ParenthesisConstraint;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The optimizer must never change the valid configurations. */
class DefaultCoreModelOptimizerTest {

    /** The groups of the root and, after the semicolon, the constraints. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                // Mandatory features
                "optional A B; Root => A | mandatory A optional B;",
                "optional A B; A | mandatory A optional B;",
                "or A B C; A | mandatory A optional B C;",
                "alternative A; | mandatory A;",
                // Features that exclude each other. This does not mean that one of them is needed
                "optional A B; A => !B, B => !A | [0..1] A B;",
                "optional A B C; !(A & B) | optional C [0..1] A B;",
                "optional A B C; A => !B & !C, B => !C | [0..1] A B C;",
                "optional A B; A => !B, Root => A or B | alternative A B;",
                "or A B; A => !B | alternative A B;",
                "[0..1] A B; A or B | alternative A B;",
                "[1..2] A B; !(A & B) | alternative A B;",
                "[0..2] A B; A or B | or A B;",
                // At least one feature is needed
                "optional A B C; A or B | optional C or A B;",
                // Constraints that say nothing new
                "optional A B; A => B, A => B | optional A B; A => B",
                "optional A B C; A => B, B => C, A => C | optional A B C; A => B, B => C",
                "or A B; Root => A or B | or A B;",
                "mandatory A optional B; B => A | mandatory A optional B;",
                // Nothing to do
                "optional A B; A => B | optional A B; A => B",
                "optional A B; !A | optional A B; !A",
                "[2..3] A B C; A => B | [2..3] A B C; A => B"
            })
    void constraintsMoveToTheTree(final String before, final String after) throws Exception {
        final FeatureModel model = parse(before);
        DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.CONSTRAINT);
        assertEquals(parse(after).toString(), model.toString());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "optional A B; !B | optional A;",
                "alternative A B; !B | mandatory A;",
                "or A B C; !C | or A B;",
                "[1..2] A B C; !C | [1..2] A B;",
                "[2..3] A B C; !C | mandatory A B;",
                "[0..2] A B C; !C | optional A B;",
                "[0..1] A B C; !C | [0..1] A B;",
                "optional A mandatory B; !A | mandatory B;",
                "optional A B C; !C, A => B or C | optional A B; A => B",
                "optional A B C; !C, A & B => C | optional A B; !(A & B)",
                "optional A B C; !C, C => A, C <=> B & !A | optional A B; !(B & !A)",
                "optional A B C; !C, !(A & !C) or B | optional A B; !A or B",
                "optional A B; A => B, A => B | optional A B; A => B, A => B"
            })
    void featuresThatAreNeverSelected(final String before, final String after) throws Exception {
        final FeatureModel model = parse(before);
        DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.UNIT_OF_VARIABILITY);
        assertEquals(parse(after).toString(), model.toString());
        assertEquals(
                parse(after).getFeatureMap().keySet(), model.getFeatureMap().keySet());
    }

    @Test
    void createsAnOrGroupForAConstraintWithAnImplication() throws Exception {
        final FeatureModel model = new UVLDeserializer().deserialize("""
				features
				    Root
				        mandatory
				            A
				        optional
				            B
				            C
				constraints
				    A => B | C
				""", UVLSerializer.UVL_FORMAT);
        DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.CONSTRAINT);
        assertEquals(List.of(), model.getOwnConstraints());
        assertTrue(TraVarTUtils.isInGroup(TraVarTUtils.getFeature(model, "C"), Group.GroupType.OR));
    }

    /** The features below it are removed too. After that, fewer constraints are needed. */
    @Test
    void fullOptimizesFeaturesAndConstraints() throws Exception {
        final FeatureModel model = read("""
				features
					Root
						optional
							A
								or
									B
									C
							D
							E
				constraints
					!A
					D | E | B
					C => D
				""");
        DefaultCoreModelOptimizer.getInstance().optimize(model);
        assertEquals(parse("or D E").toString(), model.toString());
    }

    /** These constraints cannot be written without the feature A. */
    @ParameterizedTest
    @ValueSource(strings = {"A == 3 => B", "A.cost > 3 | B", "sum(cost) > 3 | B", "sum(cost, A) > 3 | B"})
    void neededFeatures(final String constraint) throws Exception {
        final String text = """
				features
					Root
						optional
							Integer A {cost 3}
							B
							C {cost 4}
				constraints
					!A
					%s
				""".formatted(constraint);
        final FeatureModel model = read(text);
        DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.UNIT_OF_VARIABILITY);
        assertEquals(read(text).toString(), model.toString());
    }

    /** The constraint of A is also needed if A is never selected. */
    @Test
    void constraintOfFeatureThatIsNeverSelected() throws Exception {
        final String text = """
				features
					Root
						optional
							B
							C
							A {constraint B => C}
				constraints
					!A
				""";
        final FeatureModel model = read(text);
        DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.UNIT_OF_VARIABILITY);
        assertEquals(read(text).toString(), model.toString());
    }

    /** B is mandatory, but A is not. So B is not always selected, and the constraint is needed. */
    @Test
    void mandatoryFeatureBelowOptionalFeature() throws Exception {
        final String text = """
				features
					Root
						optional
							A
								mandatory
									B
							C
				constraints
					C => B
				""";
        final FeatureModel model = read(text);
        DefaultCoreModelOptimizer.getInstance().optimize(model);
        assertEquals(read(text).toString(), model.toString());
    }

    /** Comparisons and calculations are not interpreted, but equal ones are found. */
    @Test
    void constraintsWithValues() throws Exception {
        final String model = """
				features
					Root
						optional
							Integer N
							A {cost 3}
							B {cost 4}
				constraints
					A => N > 3
					sum(cost) < 6
				""";
        final FeatureModel optimized = read(model + "\tsum(cost) < 6\n\tA => N > 3\n");
        DefaultCoreModelOptimizer.getInstance().optimize(optimized);
        assertEquals(read(model).toString(), optimized.toString());
    }

    /** Such constraints belong to the feature and are not removed, but they are used. */
    @Test
    void constraintsOfFeatures() throws Exception {
        final FeatureModel model = read("""
				features
					Root
						optional
							A
							B
							C {constraint A => B}
				constraints
					A => B
				""");
        DefaultCoreModelOptimizer.getInstance().optimize(model);
        assertEquals(List.of(), model.getOwnConstraints());
        assertEquals(1, model.getFeatureConstraints().size());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "features\n\tRoot\n\t\toptional\n\t\t\tA\nconstraints\n\tA\n\t!A\n",
                "features\n\tRoot\n\t\toptional\n\t\t\tA cardinality [1..3]\nconstraints\n\tA\n"
            })
    void modelsThatAreNotChanged(final String text) throws Exception {
        final FeatureModel model = read(text);
        DefaultCoreModelOptimizer.getInstance().optimize(model);
        assertEquals(read(text).toString(), model.toString());
    }

    @Test
    void modelWithoutFeatures() {
        final FeatureModel model = new FeatureModel();
        DefaultCoreModelOptimizer.getInstance().optimize(model);
        assertNull(model.getRootFeature());
    }

    @ParameterizedTest
    @EnumSource(STRATEGY.class)
    void randomModelsKeepTheirConfigurations(final STRATEGY strategy) throws Exception {
        for (int seed = 0; seed < 500; seed++) {
            final String text = randomModel(new Random(seed));
            final Set<Set<String>> before = configurations(read(text));
            final FeatureModel model = read(text);
            DefaultCoreModelOptimizer.getInstance().optimize(model, strategy);
            assertEquals(before, configurations(read(model.toString())), () -> text + model);
        }
    }

    private static FeatureModel read(final String text) throws Exception {
        return new UVLDeserializer().deserialize(text, UVLSerializer.UVL_FORMAT);
    }

    private static FeatureModel parse(final String text) throws Exception {
        final String[] parts = text.split(";", 2);
        final StringBuilder model = new StringBuilder("features\n\tRoot\n");
        for (final String word : parts[0].trim().split(" ")) {
            model.append(word.length() == 1 ? "\t\t\t" : "\t\t").append(word).append("\n");
        }
        if (parts.length > 1 && !parts[1].isBlank()) {
            model.append("constraints\n");
            for (final String constraint : parts[1].split(",")) {
                model.append("\t").append(constraint.trim().replace("or", "|")).append("\n");
            }
        }
        return read(model.toString());
    }

    private static String randomModel(final Random random) {
        final int count = 4 + random.nextInt(5);
        final String[] types = {"optional", "optional", "mandatory", "or", "alternative", "[0..1]", "[1..2]", "[0..2]"};
        final int[] depth = new int[count];
        int next = 1;
        final List<String> lines = new ArrayList<>(List.of("\tF0"));
        while (next < count) {
            final int parent = random.nextInt(next);
            final int size = Math.min(count - next, 1 + random.nextInt(3));
            String type = types[random.nextInt(types.length)];
            if (type.contains("2]") && size < 2) {
                type = "optional";
            }
            final String indent = "\t".repeat(2 * depth[parent] + 2);
            final List<String> group = new ArrayList<>(List.of(indent + type));
            for (int i = 0; i < size; i++) {
                depth[next] = depth[parent] + 1;
                group.add(indent + "\tF" + next++);
            }
            lines.addAll(lines.indexOf("\t".repeat(2 * depth[parent] + 1) + "F" + parent) + 1, group);
        }
        final StringBuilder model = new StringBuilder("features\n" + String.join("\n", lines) + "\nconstraints\n");
        for (int i = 0; i < 1 + random.nextInt(5); i++) {
            final String first = "F" + random.nextInt(count);
            final String second = "F" + random.nextInt(count);
            final String third = "F" + random.nextInt(count);
            model.append("\t")
                    .append(
                            switch (random.nextInt(4)) {
                                case 0 -> first + " => " + second;
                                case 1 -> first + " => !" + second;
                                case 2 -> first + " | " + second;
                                default -> first + " & " + second + " => " + third;
                            })
                    .append("\n");
        }
        return model.toString();
    }

    private static Set<Set<String>> configurations(final FeatureModel model) {
        final List<Set<String>> configurations = configurations(model.getRootFeature());
        configurations.removeIf(selected -> !model.getConstraints().stream().allMatch(c -> isMet(c, selected)));
        return new HashSet<>(configurations);
    }

    private static List<Set<String>> configurations(final Feature feature) {
        List<Set<String>> result = new ArrayList<>(List.of(Set.of(feature.getFeatureName())));
        for (final Group group : feature.getChildren()) {
            result = combine(result, configurations(group));
        }
        return result;
    }

    private static List<Set<String>> configurations(final Group group) {
        final int size = group.getFeatures().size();
        final int lower =
                switch (group.GROUPTYPE) {
                    case MANDATORY -> size;
                    case OR, ALTERNATIVE -> 1;
                    case GROUP_CARDINALITY -> group.getCardinality().lower;
                    default -> 0;
                };
        final int upper =
                switch (group.GROUPTYPE) {
                    case ALTERNATIVE -> 1;
                    case GROUP_CARDINALITY -> group.getCardinality().upper;
                    default -> size;
                };
        final List<Set<String>> result = new ArrayList<>();
        for (int selection = 0; selection < 1 << size; selection++) {
            if (Integer.bitCount(selection) < lower || Integer.bitCount(selection) > upper) {
                continue;
            }
            List<Set<String>> selected = List.of(Set.of());
            for (int i = 0; i < size; i++) {
                if ((selection >> i & 1) == 1) {
                    selected =
                            combine(selected, configurations(group.getFeatures().get(i)));
                }
            }
            result.addAll(selected);
        }
        return result;
    }

    private static List<Set<String>> combine(final List<Set<String>> first, final List<Set<String>> second) {
        final List<Set<String>> result = new ArrayList<>();
        for (final Set<String> a : first) {
            for (final Set<String> b : second) {
                final Set<String> both = new HashSet<>(a);
                both.addAll(b);
                result.add(both);
            }
        }
        return result;
    }

    private static boolean isMet(final Constraint constraint, final Set<String> selected) {
        return switch (constraint) {
            case ParenthesisConstraint parenthesis -> isMet(parenthesis.getContent(), selected);
            case NotConstraint not -> !isMet(not.getContent(), selected);
            case AndConstraint and -> and.getConstraintSubParts().stream().allMatch(c -> isMet(c, selected));
            case OrConstraint or -> or.getConstraintSubParts().stream().anyMatch(c -> isMet(c, selected));
            case ImplicationConstraint i -> !isMet(i.getLeft(), selected) || isMet(i.getRight(), selected);
            case LiteralConstraint literal -> selected.contains(TraVarTUtils.getLiteralName(literal));
            default -> throw new IllegalArgumentException(constraint.toString());
        };
    }
}
