# Optimizing Models

A transformation can add constraints that only repeat what others or the feature tree already say. So that the transformations stay fast, they do not remove such constraints. The optimizer does this in a separate step. It is optional, and it works with every UVL model.

There are two ways to use it, and one module for each of them:

|Way|Module|
|---|------|
|[On the command line](#on-the-command-line)|`travart-optimizer-cli`. It adds the command `optimize` to the command line|
|[In a Java program](#in-a-java-program)|`travart-optimizer`|

## On the Command Line

With the module `travart-optimizer-cli`, the [command line](CommandLine.md) has the command `optimize`:

```
travart optimize car.uvl optimized --strategy CONSTRAINT
```

The first argument is a UVL model or a folder with UVL models, the second one is another folder for the results. The names of the files stay the same. For each model, the command shows what changed, e.g., `car.uvl: features 11 -> 11, constraints 3 -> 1`.

A model in another language is transformed to UVL first. To optimize between two languages, transform the model to UVL, optimize it, and transform the result to the target language.

## In a Java Program

Add `travart-optimizer` to the dependencies. The optimizer changes the given model:

```java
DefaultCoreModelOptimizer.getInstance().optimize(model, STRATEGY.CONSTRAINT);
```

## What It Does

A SAT solver proves every change, so the valid configurations always stay the same. The strategy `CONSTRAINT`

1. makes features mandatory that are selected in every configuration with their parent,
2. creates groups if this makes a constraint unnecessary: `alternative`, `or`, or `[0..1]` for features that only exclude each other,
3. removes constraints that say nothing new.

The strategy `UNIT_OF_VARIABILITY` removes features that can never be selected, with their attributes, and replaces them by "false" in the constraints. `FULL` does both and is the default.

**Good to know:**

- The tree can change. If the additional information of a roundtrip is needed later, do not optimize the model in between.
- Comparisons and calculations, e.g., `sum(cost) < 6`, are not interpreted. Such a constraint is only removed if the same comparison appears again.
- Constraints that are written at a feature are used, but not removed.
- A feature that can never be selected stays if it, or a feature below it, has a constraint, is used in a constraint of another feature, or is used in a comparison or calculation.
- Models without a valid configuration, with imports, or with features that have a cardinality are not changed.
- The larger the model, the longer it takes: about 2 seconds for 1,400 features and 1,000 constraints, about 30 seconds for a Linux model with 6,500 features and 3,500 constraints, and about 50 seconds for an automotive model with 18,600 features.
