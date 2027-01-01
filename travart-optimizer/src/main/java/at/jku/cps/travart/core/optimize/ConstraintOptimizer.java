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

import at.jku.cps.travart.core.optimize.ConfigurationSolver.OwnConstraint;
import de.vill.model.Cardinality;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import de.vill.model.Group;
import de.vill.model.Group.GroupType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.logicng.datastructures.Assignment;
import org.logicng.datastructures.Tristate;
import org.logicng.formulas.Variable;

/**
 * Moves the information of constraints to the feature tree and removes the
 * constraints that say nothing new. The valid configurations stay the same,
 * because a solver proves every change.
 */
class ConstraintOptimizer {

    private final FeatureModel model;
    private final ConfigurationSolver solver;
    private int createdGroups;

    /** The model needs at least one valid configuration. */
    ConstraintOptimizer(final FeatureModel model, final ConfigurationSolver solver) {
        this.model = model;
        this.solver = solver;
    }

    void optimize() {
        findMandatoryFeatures();
        removeRedundantConstraints();
        if (findGroups()) {
            removeRedundantConstraints();
        }
    }

    /** A feature becomes mandatory if every configuration with its parent contains it. */
    private void findMandatoryFeatures() {
        final Map<Feature, Group> candidates = new IdentityHashMap<>();
        final List<Feature> order = new ArrayList<>();
        for (final Feature parent : solver.getFeatures()) {
            for (final Group group : parent.getChildren()) {
                if (group.GROUPTYPE == GroupType.OPTIONAL
                        || group.GROUPTYPE == GroupType.OR
                        || group.GROUPTYPE == GroupType.ALTERNATIVE
                                && group.getFeatures().size() == 1) {
                    for (final Feature feature : group.getFeatures()) {
                        candidates.put(feature, group);
                        order.add(feature);
                    }
                }
            }
        }

        for (final Feature feature : order) {
            // One configuration can show for many features that they are not mandatory
            while (candidates.containsKey(feature)) {
                final Feature parent = candidates.get(feature).getParentFeature();
                final Tristate withoutFeature = solver.findConfiguration(List.of(parent), List.of(feature));
                if (withoutFeature == Tristate.TRUE) {
                    final Assignment configuration = solver.getConfiguration();
                    candidates
                            .entrySet()
                            .removeIf(entry -> solver.isSelected(
                                            configuration, entry.getValue().getParentFeature())
                                    && !solver.isSelected(configuration, entry.getKey()));
                } else {
                    candidates.remove(feature);
                    if (withoutFeature == Tristate.FALSE && solver.isPossible(List.of(feature), List.of())) {
                        makeMandatory(parent, feature);
                        solver.addMandatory(parent, feature);
                    }
                }
            }
        }
    }

    private static void makeMandatory(final Feature parent, final Feature feature) {
        final Group group = feature.getParentGroup();
        final List<Group> groups = parent.getChildren();
        final int index = indexOf(groups, group);
        removeFeature(group, feature);
        Group mandatory = groups.stream()
                .filter(g -> g.GROUPTYPE == GroupType.MANDATORY)
                .findFirst()
                .orElse(null);
        if (group.GROUPTYPE == GroupType.OR && !group.getFeatures().isEmpty()) {
            // The mandatory feature already fulfills the or group
            group.GROUPTYPE = GroupType.OPTIONAL;
        }
        if (mandatory == null) {
            mandatory = new Group(GroupType.MANDATORY);
            insertGroup(parent, mandatory, index);
        }
        addFeature(mandatory, feature);
        if (group.getFeatures().isEmpty()) {
            groups.remove(indexOf(groups, group));
        }
    }

    /** Starts with the last constraint, so that the first one of equal constraints stays. */
    private void removeRedundantConstraints() {
        final Set<Object> redundant = Collections.newSetFromMap(new IdentityHashMap<>());
        for (final OwnConstraint constraint :
                List.copyOf(solver.getOwnConstraints()).reversed()) {
            if (solver.isRedundant(constraint, null)) {
                solver.remove(constraint);
                redundant.add(constraint.constraint());
            }
        }
        model.getOwnConstraints().removeIf(redundant::contains);
    }

    /** Creates groups for features of the same parent, but only if this makes a constraint unnecessary. */
    private boolean findGroups() {
        for (final Feature parent : List.copyOf(solver.getFeatures())) {
            for (final Group group : List.copyOf(parent.getChildren())) {
                final List<OwnConstraint> constraints = solver.getOwnConstraints().stream()
                        .filter(constraint -> getMembers(group, constraint).size() > 1)
                        .toList();
                if (constraints.isEmpty()) {
                    continue;
                }
                switch (group.GROUPTYPE) {
                    case OPTIONAL -> {
                        findExcludingFeatures(parent, group, constraints);
                        findOrGroups(parent, group, constraints);
                    }
                    case OR -> {
                        if (excludeEachOther(group.getFeatures())) {
                            createGroup(parent, group, group.getFeatures(), true, true, constraints);
                        }
                    }
                    case GROUP_CARDINALITY -> findBetterCardinality(parent, group, constraints);
                    default -> {
                        // Nothing to find
                    }
                }
            }
        }
        return createdGroups > 0;
    }

    private void findExcludingFeatures(final Feature parent, final Group group, final List<OwnConstraint> constraints) {
        // Only features that share a constraint are compared, all others would need too much time
        final Map<Feature, Set<Feature>> excluded = new IdentityHashMap<>();
        for (final OwnConstraint constraint : constraints) {
            final List<Feature> members = getMembers(group, constraint);
            for (final Feature first : members) {
                for (final Feature second : members) {
                    if (first != second
                            && !excluded.getOrDefault(first, Set.of()).contains(second)
                            && excludeEachOther(List.of(first, second))) {
                        excluded.computeIfAbsent(first, ConstraintOptimizer::newSet)
                                .add(second);
                        excluded.computeIfAbsent(second, ConstraintOptimizer::newSet)
                                .add(first);
                    }
                }
            }
        }

        for (final Feature first : List.copyOf(group.getFeatures())) {
            if (first.getParentGroup() != group || !excluded.containsKey(first)) {
                continue;
            }
            final List<Feature> members = new ArrayList<>(List.of(first));
            for (final Feature other : group.getFeatures()) {
                if (other != first
                        && members.stream()
                                .allMatch(member -> excluded.get(member).contains(other))) {
                    members.add(other);
                }
            }
            if (members.size() > 1) {
                createGroup(parent, group, members, needsOneOf(parent, members), true, constraints);
            }
        }
    }

    private void findOrGroups(final Feature parent, final Group group, final List<OwnConstraint> constraints) {
        for (final OwnConstraint constraint : constraints) {
            final List<Feature> members = getMembers(group, constraint);
            if (members.size() > 1 && needsOneOf(parent, members)) {
                createGroup(parent, group, members, true, false, constraints);
            }
        }
    }

    private void findBetterCardinality(final Feature parent, final Group group, final List<OwnConstraint> constraints) {
        final int lower = group.getCardinality().lower;
        final int upper = group.getCardinality().upper;
        if (lower > 1) {
            return;
        }
        final List<Feature> features = group.getFeatures();
        final boolean atLeastOne = lower == 1 || needsOneOf(parent, features);
        final boolean atMostOne = upper <= 1 || excludeEachOther(features);
        if (atMostOne && (atLeastOne || upper > 1)) {
            createGroup(parent, group, features, atLeastOne, true, constraints);
        } else if (atLeastOne && lower == 0 && upper >= features.size()) {
            createGroup(parent, group, features, true, false, constraints);
        }
    }

    private void createGroup(
            final Feature parent,
            final Group oldGroup,
            final List<Feature> features,
            final boolean atLeastOne,
            final boolean atMostOne,
            final List<OwnConstraint> constraints) {
        final List<Feature> members = List.copyOf(features);
        final Variable suggestion = solver.suggestGroup(parent, members, atLeastOne, atMostOne);
        final boolean isUseful = constraints.stream()
                .filter(solver.getOwnConstraints()::contains)
                .filter(constraint -> members.stream()
                                .filter(m -> solver.contains(constraint, m))
                                .count()
                        > 1)
                .anyMatch(constraint -> solver.isRedundant(constraint, suggestion));
        if (!isUseful) {
            solver.reject(suggestion);
            return;
        }
        solver.accept(suggestion);
        createdGroups++;

        final Group group;
        if (atLeastOne) {
            group = new Group(atMostOne ? GroupType.ALTERNATIVE : GroupType.OR);
        } else {
            group = new Group(GroupType.GROUP_CARDINALITY);
            group.setCardinality(new Cardinality(0, 1));
        }
        insertGroup(parent, group, indexOf(parent.getChildren(), oldGroup) + 1);
        members.forEach(member -> {
            removeFeature(oldGroup, member);
            addFeature(group, member);
        });
        if (oldGroup.getFeatures().isEmpty()) {
            parent.getChildren().remove(indexOf(parent.getChildren(), oldGroup));
        }
    }

    /** Returns if at most one of the features can be selected. Features that are never selected do not count. */
    private boolean excludeEachOther(final List<Feature> features) {
        for (int i = 0; i < features.size(); i++) {
            for (int j = i + 1; j < features.size(); j++) {
                if (solver.isPossible(List.of(features.get(i), features.get(j)), List.of())) {
                    return false;
                }
            }
        }
        return features.stream().allMatch(feature -> solver.isPossible(List.of(feature), List.of()));
    }

    private boolean needsOneOf(final Feature parent, final List<Feature> features) {
        return !solver.isPossible(List.of(parent), features);
    }

    private List<Feature> getMembers(final Group group, final OwnConstraint constraint) {
        return group.getFeatures().stream()
                .filter(feature -> solver.contains(constraint, feature))
                .toList();
    }

    private static Set<Feature> newSet(final Feature feature) {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /** Groups of the same type below the same feature are equal, so {@link List#indexOf(Object)} is not safe. */
    private static int indexOf(final List<Group> groups, final Group group) {
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i) == group) {
                return i;
            }
        }
        throw new IllegalArgumentException("The group does not belong to this feature");
    }

    /** Uses {@code addAll}, because {@code add} with an index replaces the old group in the UVL library. */
    private static void insertGroup(final Feature parent, final Group group, final int index) {
        parent.getChildren().addAll(index, List.of(group));
    }

    private static void removeFeature(final Group group, final Feature feature) {
        group.getFeatures().removeIf(member -> member == feature);
    }

    private static void addFeature(final Group group, final Feature feature) {
        group.getFeatures().add(feature);
        feature.setParentGroup(group);
    }
}
