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
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import de.vill.model.Group;
import de.vill.model.constraint.AndConstraint;
import de.vill.model.constraint.Constraint;
import de.vill.model.constraint.EquivalenceConstraint;
import de.vill.model.constraint.ImplicationConstraint;
import de.vill.model.constraint.LiteralConstraint;
import de.vill.model.constraint.NotConstraint;
import de.vill.model.constraint.OrConstraint;
import de.vill.model.constraint.ParenthesisConstraint;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.logicng.backbones.Backbone;
import org.logicng.backbones.BackboneType;
import org.logicng.datastructures.Assignment;
import org.logicng.datastructures.Tristate;
import org.logicng.formulas.CType;
import org.logicng.formulas.Formula;
import org.logicng.formulas.FormulaFactory;
import org.logicng.formulas.Literal;
import org.logicng.formulas.Variable;
import org.logicng.handlers.SATHandler;
import org.logicng.solvers.MiniSat;
import org.logicng.solvers.SATSolver;
import org.logicng.solvers.functions.BackboneFunction;
import org.logicng.solvers.sat.MiniSatConfig;

/**
 * Answers questions about the valid configurations of a feature model with a
 * SAT solver.
 * <p>
 * Comparisons and calculations, e.g., {@code sum(cost) < 6}, are not
 * interpreted. Each of them can be true or false, so an answer is never wrong,
 * but "no" can also mean that the solver does not know.
 */
class ConfigurationSolver {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The solver gives up a question after so many conflicts. */
    private static final int MAX_CONFLICTS = 20_000;

    /** So many configurations are remembered, because they can answer the next questions too. */
    private static final int MAX_CONFIGURATIONS = 50;

    private final FormulaFactory f = new FormulaFactory();
    /**
     * Knows the whole model. The configurations never change, so nothing is ever
     * removed.
     */
    private final SATSolver complete = newSolver();
    /** Here, every own constraint has a switch. */
    private final SATSolver switchable = newSolver();

    private final Map<String, Feature> features = new LinkedHashMap<>();
    private final Map<Feature, Variable> variables = new IdentityHashMap<>();
    /** The own constraints that are still in the model. */
    private final List<OwnConstraint> ownConstraints = new ArrayList<>();

    private final Deque<Assignment> lastConfigurations = new ArrayDeque<>();
    private int switches;

    /** A constraint of the model that can be switched off in the solver. */
    record OwnConstraint(Constraint constraint, Formula formula, Variable isOn) {}

    ConfigurationSolver(final FeatureModel model) {
        addFeatures(model.getRootFeature());
        add(variable(model.getRootFeature()));
        features.values().forEach(feature -> feature.getChildren().forEach(group -> addGroup(feature, group)));
        model.getFeatureConstraints().forEach(constraint -> add(toFormula(constraint)));
        for (final Constraint constraint : model.getOwnConstraints()) {
            final Formula formula = toFormula(constraint);
            final Variable isOn = newSwitch();
            complete.add(formula);
            switchable.add(f.implication(isOn, formula));
            ownConstraints.add(new OwnConstraint(constraint, formula, isOn));
        }
    }

    private SATSolver newSolver() {
        return MiniSat.miniSat(
                f,
                MiniSatConfig.builder()
                        .cnfMethod(MiniSatConfig.CNFMethod.PG_ON_SOLVER)
                        .build());
    }

    private void add(final Formula formula) {
        complete.add(formula);
        switchable.add(formula);
    }

    Collection<Feature> getFeatures() {
        return features.values();
    }

    List<OwnConstraint> getOwnConstraints() {
        return ownConstraints;
    }

    /** Returns if there is a valid configuration with all the given features and none of the excluded ones. */
    boolean isPossible(final Collection<Feature> selected, final Collection<Feature> excluded) {
        for (final Assignment configuration : lastConfigurations) {
            if (selected.stream().allMatch(feature -> isSelected(configuration, feature))
                    && excluded.stream().noneMatch(feature -> isSelected(configuration, feature))) {
                return true;
            }
        }
        final Tristate result = findConfiguration(selected, excluded);
        if (result == Tristate.TRUE) {
            lastConfigurations.addFirst(getConfiguration());
            if (lastConfigurations.size() > MAX_CONFIGURATIONS) {
                lastConfigurations.removeLast();
            }
        }
        return result != Tristate.FALSE;
    }

    /** Looks for such a configuration. {@code UNDEF} means that it is not known. */
    Tristate findConfiguration(final Collection<Feature> selected, final Collection<Feature> excluded) {
        final List<Literal> assumptions = new ArrayList<>();
        selected.forEach(feature -> assumptions.add(variable(feature)));
        excluded.forEach(feature -> assumptions.add(variable(feature).negate()));
        return complete.sat(new ConflictLimit(), assumptions);
    }

    /** Returns the names of the features that are in no valid configuration. */
    Set<String> findUnselectableFeatures() {
        final Backbone backbone = complete.execute(BackboneFunction.builder()
                .type(BackboneType.ONLY_NEGATIVE)
                .variables(variables(features.values()))
                .handler(new ConflictLimit())
                .build());
        if (backbone == null) {
            LOGGER.warn("The solver gave up, so no feature is removed");
            return Set.of();
        }
        return features.values().stream()
                .filter(feature -> backbone.getNegativeBackbone().contains(variable(feature)))
                .map(Feature::getFeatureName)
                .collect(Collectors.toSet());
    }

    /** Returns the last configuration that was found. */
    Assignment getConfiguration() {
        final Assignment configuration = complete.model();
        // Without it, every question searches a list
        configuration.convertToFastEvaluable();
        return configuration;
    }

    boolean isSelected(final Assignment configuration, final Feature feature) {
        return configuration.evaluateLit(variable(feature));
    }

    /**
     * Returns if the rest of the model already ensures the constraint.
     *
     * @param group a switch that is on for this question too, or null
     */
    boolean isRedundant(final OwnConstraint constraint, final Variable group) {
        final List<Literal> assumptions = switchOnAllExcept(constraint);
        if (group != null) {
            assumptions.add(group);
        }
        final Variable isViolated = newSwitch();
        switchable.add(f.implication(isViolated, f.not(constraint.formula())));
        assumptions.add(isViolated);
        final boolean redundant = switchable.sat(new ConflictLimit(), assumptions) == Tristate.FALSE;
        switchable.add(isViolated.negate());
        return redundant;
    }

    void remove(final OwnConstraint constraint) {
        ownConstraints.remove(constraint);
        switchable.add(constraint.isOn().negate());
    }

    /** Adds what is true if the features are always selected together with their parent. */
    void addMandatory(final Feature parent, final Feature child) {
        switchable.add(f.implication(variable(parent), variable(child)));
    }

    /**
     * Adds a group as a suggestion. It is only used after {@link #accept(Variable)}.
     *
     * @param atLeastOne the parent needs one of the features
     * @param atMostOne  the features exclude each other
     */
    Variable suggestGroup(
            final Feature parent, final List<Feature> members, final boolean atLeastOne, final boolean atMostOne) {
        final Variable group = newSwitch();
        if (atLeastOne) {
            switchable.add(f.or(group.negate(), variable(parent).negate(), f.or(variables(members))));
        }
        if (atMostOne) {
            for (int i = 0; i < members.size(); i++) {
                for (int j = i + 1; j < members.size(); j++) {
                    switchable.add(f.or(
                            group.negate(),
                            variable(members.get(i)).negate(),
                            variable(members.get(j)).negate()));
                }
            }
        }
        return group;
    }

    void accept(final Variable group) {
        switchable.add(group);
    }

    void reject(final Variable group) {
        switchable.add(group.negate());
    }

    /** Returns if the constraint contains the feature. Comparisons and calculations are not searched. */
    boolean contains(final OwnConstraint constraint, final Feature feature) {
        return constraint.formula().variables().contains(variable(feature));
    }

    private List<Literal> switchOnAllExcept(final OwnConstraint off) {
        final List<Literal> assumptions = new ArrayList<>();
        for (final OwnConstraint constraint : ownConstraints) {
            if (constraint != off) {
                assumptions.add(constraint.isOn());
            }
        }
        return assumptions;
    }

    private void addFeatures(final Feature feature) {
        features.put(feature.getFeatureName(), feature);
        feature.getChildren().forEach(group -> group.getFeatures().forEach(this::addFeatures));
    }

    private void addGroup(final Feature parentFeature, final Group group) {
        final Variable parent = variable(parentFeature);
        final List<Variable> members = variables(group.getFeatures());
        members.forEach(member -> add(f.implication(member, parent)));
        if (members.isEmpty()) {
            return;
        }
        switch (group.GROUPTYPE) {
            case MANDATORY -> members.forEach(member -> add(f.implication(parent, member)));
            case OR -> add(f.or(parent.negate(), f.or(members)));
            case ALTERNATIVE -> {
                add(f.or(parent.negate(), f.or(members)));
                add(f.amo(members));
            }
            case GROUP_CARDINALITY ->
                addCardinality(parent, members, group.getCardinality().lower, group.getCardinality().upper);
            default -> {
                // The features of an optional group only need their parent
            }
        }
    }

    private void addCardinality(final Variable parent, final List<Variable> members, final int lower, final int upper) {
        if (upper < members.size()) {
            add(f.cc(CType.LE, upper, members));
        }
        if (lower > 0) {
            // The lower bound is only needed if the parent is selected
            final List<Literal> literals = new ArrayList<>(members);
            literals.add(parent);
            final int[] coefficients = new int[literals.size()];
            Arrays.fill(coefficients, 1);
            coefficients[members.size()] = -lower;
            add(f.pbc(CType.GE, 0, literals.toArray(Literal[]::new), coefficients));
        }
    }

    private Formula toFormula(final Constraint constraint) {
        return switch (constraint) {
            case ParenthesisConstraint parenthesis -> toFormula(parenthesis.getContent());
            case NotConstraint not -> f.not(toFormula(not.getContent()));
            case AndConstraint and ->
                f.and(and.getConstraintSubParts().stream().map(this::toFormula).toList());
            case OrConstraint or ->
                f.or(or.getConstraintSubParts().stream().map(this::toFormula).toList());
            case ImplicationConstraint implication ->
                f.implication(toFormula(implication.getLeft()), toFormula(implication.getRight()));
            case EquivalenceConstraint equivalence ->
                f.equivalence(toFormula(equivalence.getLeft()), toFormula(equivalence.getRight()));
            case LiteralConstraint literal
            when isFeature(literal) -> variable(features.get(TraVarTUtils.getLiteralName(literal)));
            // Comparisons, calculations and attributes: the same text has the same value
            default -> f.variable("text " + constraint);
        };
    }

    private boolean isFeature(final LiteralConstraint literal) {
        return !(literal.getReference() instanceof Attribute<?>)
                && features.containsKey(TraVarTUtils.getLiteralName(literal));
    }

    private Variable variable(final Feature feature) {
        return variables.computeIfAbsent(feature, key -> f.variable("feature " + key.getFeatureName()));
    }

    private List<Variable> variables(final Collection<Feature> members) {
        return members.stream().map(this::variable).toList();
    }

    private Variable newSwitch() {
        return f.variable("switch " + switches++);
    }

    /** A limit without a time, so that the result is the same on every computer. */
    private static final class ConflictLimit implements SATHandler {

        private int conflicts;

        @Override
        public void started() {
            conflicts = 0;
        }

        @Override
        public boolean aborted() {
            return conflicts > MAX_CONFLICTS;
        }

        @Override
        public boolean detectedConflict() {
            conflicts++;
            return !aborted();
        }

        @Override
        public void finishedSolving() {
            // Nothing to do
        }
    }
}
