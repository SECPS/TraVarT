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

import at.jku.cps.travart.core.helpers.TraVarTUtils;
import de.vill.model.Attribute;
import de.vill.model.Cardinality;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import de.vill.model.GlobalAttribute;
import de.vill.model.Group;
import de.vill.model.Group.GroupType;
import de.vill.model.building.VariableReference;
import de.vill.model.constraint.AndConstraint;
import de.vill.model.constraint.Constraint;
import de.vill.model.constraint.EquivalenceConstraint;
import de.vill.model.constraint.ExpressionConstraint;
import de.vill.model.constraint.ImplicationConstraint;
import de.vill.model.constraint.LiteralConstraint;
import de.vill.model.constraint.NotConstraint;
import de.vill.model.constraint.OrConstraint;
import de.vill.model.constraint.ParenthesisConstraint;
import de.vill.model.expression.AggregateFunctionExpression;
import de.vill.model.expression.Expression;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;

/**
 * Removes the features that can never be selected. The valid configurations
 * stay the same, because none of them contains such a feature.
 */
class FeatureOptimizer {

    /** What is left of a constraint if it is always true or always false without the removed features. */
    private static final Constraint TRUE = TraVarTUtils.createLiteral("true");

    private static final Constraint FALSE = TraVarTUtils.createLiteral("false");

    private final FeatureModel model;
    private final ConfigurationSolver solver;
    private final Set<String> removed = new HashSet<>();

    /** The model needs at least one valid configuration. */
    FeatureOptimizer(final FeatureModel model, final ConfigurationSolver solver) {
        this.model = model;
        this.solver = solver;
    }

    void optimize() {
        final Set<String> unselectable = solver.findUnselectableFeatures();
        final Set<String> needed = findNeededFeatures();
        removeFeatures(model.getRootFeature(), unselectable, needed);
        if (removed.isEmpty()) {
            return;
        }

        removed.forEach(model.getFeatureMap()::remove);
        final ListIterator<Constraint> constraints = model.getOwnConstraints().listIterator();
        while (constraints.hasNext()) {
            final Constraint constraint = constraints.next();
            final Constraint simplified = simplify(constraint);
            if (simplified == TRUE) {
                constraints.remove();
            } else if (simplified != constraint) {
                constraints.set(simplified);
            }
        }
    }

    /**
     * Some features cannot be removed, even if they are never selected: the ones
     * with a constraint, and the ones in a constraint that cannot be changed.
     */
    private Set<String> findNeededFeatures() {
        final Set<String> needed = new HashSet<>();
        final Set<String> attributes = new HashSet<>();
        model.getOwnConstraints().forEach(constraint -> addValues(constraint, needed, attributes));
        for (final Constraint constraint : model.getFeatureConstraints()) {
            addValues(constraint, needed, attributes);
            constraint.getReferences().forEach(reference -> addReference(reference, needed, attributes));
        }
        attributes.add("constraint");
        attributes.add("constraints");
        solver.getFeatures().stream()
                .filter(feature -> feature.getAttributes().keySet().stream().anyMatch(attributes::contains))
                .forEach(feature -> needed.add(feature.getFeatureName()));
        return needed;
    }

    /** Adds the features and attributes of comparisons and calculations. */
    private static void addValues(
            final Constraint constraint, final Set<String> features, final Set<String> attributes) {
        if (constraint instanceof ExpressionConstraint expressions) {
            addExpression(expressions.getLeft(), features);
            addExpression(expressions.getRight(), features);
        }
        if (constraint instanceof ExpressionConstraint
                || constraint instanceof LiteralConstraint literal && literal.getReference() instanceof Attribute<?>) {
            constraint.getReferences().forEach(reference -> addReference(reference, features, attributes));
        } else {
            constraint.getConstraintSubParts().forEach(part -> addValues(part, features, attributes));
        }
    }

    /** In {@code sum(cost, A)}, the feature A is not one of the references. */
    private static void addExpression(final Expression expression, final Set<String> features) {
        if (expression instanceof AggregateFunctionExpression function && function.getRootFeature() != null) {
            features.add(function.getRootFeature().getFeatureName());
        }
        expression.getExpressionSubParts().forEach(part -> addExpression(part, features));
    }

    private static void addReference(
            final VariableReference reference, final Set<String> features, final Set<String> attributes) {
        switch (reference) {
            case Attribute<?> attribute -> features.add(attribute.getFeature().getFeatureName());
            case GlobalAttribute attribute -> attributes.add(attribute.getIdentifier());
            default -> features.add(reference.getIdentifier());
        }
    }

    /** Without a selectable parent, no feature below it is selectable. So always whole subtrees are removed. */
    private void removeFeatures(final Feature parent, final Set<String> unselectable, final Set<String> needed) {
        for (final Group group : List.copyOf(parent.getChildren())) {
            final int before = group.getFeatures().size();
            for (final Feature feature : List.copyOf(group.getFeatures())) {
                if (!unselectable.contains(feature.getFeatureName())) {
                    removeFeatures(feature, unselectable, needed);
                } else {
                    final List<String> names = getNames(feature);
                    if (names.stream().noneMatch(needed::contains)) {
                        removed.addAll(names);
                        group.getFeatures().removeIf(member -> member == feature);
                    }
                }
            }
            if (group.getFeatures().isEmpty()) {
                parent.getChildren().removeIf(g -> g == group);
            } else if (group.getFeatures().size() < before) {
                adaptGroup(group);
            }
        }
    }

    private static List<String> getNames(final Feature feature) {
        final List<String> names = new ArrayList<>(List.of(feature.getFeatureName()));
        feature.getChildren().forEach(g -> g.getFeatures().forEach(f -> names.addAll(getNames(f))));
        return names;
    }

    private static void adaptGroup(final Group group) {
        final int size = group.getFeatures().size();
        switch (group.GROUPTYPE) {
            case OR, ALTERNATIVE -> {
                if (size == 1) {
                    group.GROUPTYPE = GroupType.MANDATORY;
                }
            }
            case GROUP_CARDINALITY -> {
                final int lower = group.getCardinality().lower;
                final int upper = Math.min(group.getCardinality().upper, size);
                if (lower == size) {
                    group.GROUPTYPE = GroupType.MANDATORY;
                } else if (lower == 0 && upper == size) {
                    group.GROUPTYPE = GroupType.OPTIONAL;
                } else {
                    group.setCardinality(new Cardinality(lower, upper));
                }
            }
            default -> {
                // Mandatory and optional groups stay as they are
            }
        }
    }

    /** Replaces the removed features by false. Returns the same constraint if it contains none of them. */
    private Constraint simplify(final Constraint constraint) {
        return switch (constraint) {
            case LiteralConstraint literal -> removed.contains(TraVarTUtils.getLiteralName(literal)) ? FALSE : literal;
            case ParenthesisConstraint parenthesis -> {
                final Constraint content = simplify(parenthesis.getContent());
                if (content == parenthesis.getContent()) {
                    yield parenthesis;
                }
                yield isShort(content) ? content : new ParenthesisConstraint(content);
            }
            case NotConstraint not -> {
                final Constraint content = simplify(not.getContent());
                yield content == not.getContent() ? not : negate(content);
            }
            case AndConstraint and -> simplifyParts(and, FALSE, TRUE);
            case OrConstraint or -> simplifyParts(or, TRUE, FALSE);
            case ImplicationConstraint implication -> {
                final Constraint left = simplify(implication.getLeft());
                final Constraint right = simplify(implication.getRight());
                if (left == implication.getLeft() && right == implication.getRight()) {
                    yield implication;
                }
                if (left == FALSE || right == TRUE) {
                    yield TRUE;
                }
                if (left == TRUE) {
                    yield right;
                }
                yield right == FALSE ? negate(left) : new ImplicationConstraint(left, right);
            }
            case EquivalenceConstraint equivalence -> {
                final Constraint left = simplify(equivalence.getLeft());
                final Constraint right = simplify(equivalence.getRight());
                if (left == equivalence.getLeft() && right == equivalence.getRight()) {
                    yield equivalence;
                }
                if (left == TRUE || left == FALSE) {
                    yield left == TRUE ? right : negate(right);
                }
                if (right == TRUE || right == FALSE) {
                    yield right == TRUE ? left : negate(left);
                }
                yield new EquivalenceConstraint(left, right);
            }
            default -> constraint;
        };
    }

    /**
     * @param decisive  this value of a part is the value of the whole constraint
     * @param redundant parts with this value are left out
     */
    private Constraint simplifyParts(
            final Constraint constraint, final Constraint decisive, final Constraint redundant) {
        final List<Constraint> parts = new ArrayList<>();
        boolean isChanged = false;
        for (final Constraint part : constraint.getConstraintSubParts()) {
            final Constraint simplified = simplify(part);
            isChanged |= simplified != part;
            if (simplified == decisive) {
                return decisive;
            }
            if (simplified != redundant) {
                parts.add(simplified);
            }
        }
        if (!isChanged) {
            return constraint;
        }
        if (parts.size() < 2) {
            return parts.isEmpty() ? redundant : parts.get(0);
        }
        final Constraint[] array = parts.toArray(Constraint[]::new);
        return constraint instanceof AndConstraint ? new AndConstraint(array) : new OrConstraint(array);
    }

    private static Constraint negate(final Constraint constraint) {
        if (constraint == TRUE || constraint == FALSE) {
            return constraint == TRUE ? FALSE : TRUE;
        }
        if (constraint instanceof NotConstraint not) {
            return not.getContent();
        }
        return new NotConstraint(
                constraint instanceof ParenthesisConstraint || isShort(constraint)
                        ? constraint
                        : new ParenthesisConstraint(constraint));
    }

    private static boolean isShort(final Constraint constraint) {
        return constraint instanceof LiteralConstraint || constraint instanceof NotConstraint;
    }
}
