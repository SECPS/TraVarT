# Optimizing Models

A transformation can add constraints that only repeat what the feature tree already says. So that the transformations stay fast, such constraints are removed in a separate step, the `DefaultCoreModelOptimizer`:

```java
DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.CONSTRAINT);
```

A SAT solver proves every change, so the valid configurations always stay the same. The strategy `CONSTRAINT`

1. makes features mandatory that are selected in every configuration with their parent,
2. creates groups if this makes a constraint unnecessary: `alternative`, `or`, or `[0..1]` for features that only exclude each other,
3. removes constraints that say nothing new.

The strategy `UNIT_OF_VARIABILITY` removes features that can never be selected, with their attributes, and replaces them by "false" in the constraints. `FULL` does both and is the default.

- Comparisons and calculations, e.g., `sum(cost) < 6`, are not interpreted. Such a constraint is only removed if the same comparison appears again.
- Constraints that are written at a feature are used, but not removed.
- A feature that can never be selected stays if it, or a feature below it, has a constraint, is used in a constraint of another feature, or is used in a comparison or calculation.
- Models without a valid configuration, with imports, or with features that have a cardinality are not changed.
- The larger the model, the longer it takes: about 2 seconds for 1,400 features and 1,000 constraints, about 30 seconds for a Linux model with 6,500 features and 3,500 constraints, and about 50 seconds for an automotive model with 18,600 features.
