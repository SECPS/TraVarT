# Measuring Transformations

There are two ways to measure, and one module for each of them:

|Way|Module|
|---|------|
|[On the command line](#on-the-command-line), for many models|`travart-benchmark-cli`. It adds the command `benchmark` to the command line|
|[In a Java program](#in-a-java-program)|`travart-benchmark`|

The plugins do not need a special class for this.

## On the Command Line

With the module `travart-benchmark-cli`, the [command line](CommandLine.md) has the command `benchmark`. It works like the command `transform`, and measures the transformations:

```
travart benchmark models results --source-type UVL --target-type Kconfig --write-benchmarks times.csv
```

This transforms all models in the folder `models`, and writes one line for each model into `times.csv`. In addition to the options of `transform`, there are:

|Option|Meaning|
|------|-------|
|`--write-benchmarks`, `-wb`|The CSV file for the results. If it exists, the results are added at the end, and models that are already in it are skipped. Without this option, the results are only shown|
|`--benchmark`, `-b`|What is measured, separated by commas: `complexity`, `modelSize`, `transformationTime`. Everything if not given|
|`--reverse-transformation`|Transforms the models back directly, and measures only the way back|

With `--no-serialize`, only the results of the measurement are written, not the transformed models.

## In a Java Program

Add `travart-benchmark` to the dependencies. A `Measurement` transforms a model with a plugin, and stores the results:

```java
Measurement measurement = new Measurement();
KconfigModel model = measurement.transform(new KconfigPluginImpl(), uvl, "car", STRATEGY.ONE_WAY);
Map<String, Number> results = measurement.getResults();
```

`results` contains the columns that are described below, e.g., `transformationTime`. A value that the plugin does not report is `null`.

- Create a new `Measurement` for every model. If you use the same object for two steps, e.g., from Kconfig to UVL and from UVL to DOPLER, it measures both together.
- `new Measurement(new Benchmarks().withNames(List.of("modelSize")))` measures only the size.

## The Results

|Column|Benchmark|Meaning|
|------|---------|-------|
|`fileName`, `targetType`|always|The model and the target language|
|`result`|always|`SUCCESS`, or what went wrong, e.g., `FAILED_TRANSFORMATION` or `TIMEOUT_DESERIALIZATION`|
|`deserializationTime`|always|Time to read the model, in microseconds|
|`complexity`|`complexity`|How often the plugin needed several elements for one element, or an additional constraint|
|`initialSize`, `finalSize`|`modelSize`|Number of elements before and after the transformation|
|`expectedDiff`|`modelSize`|Number of new elements that the plugin reported|
|`transformationTime`|`transformationTime`|Time of the transformation in microseconds, without reading, counting and writing|

- **An empty cell** means that the plugin does not report this value, or that the model could not be transformed. It is not the same as `0`.
- **The sizes** are counted differently for each language, e.g., features in UVL and options of decisions in DOPLER. Do not compare them between languages.
- **Two steps,** e.g., from Kconfig to DOPLER: the time is the one of both steps. The sizes are the ones of the first and the last model.
- **The first transformations are slower,** because Java has just started. The option `--verbose` also makes them slower.

## What a Plugin Has to Do

|Measurement|The plugin|
|-----------|----------|
|Time|nothing, the time is measured from outside|
|Sizes|returns its statistics in `IPlugin.getStatistics()`|
|New elements and complexity|has a transformer that also implements `IObservableTransformer`|

The interface is part of `travart-core`, so a plugin never depends on one of these modules. The transformer tells an observer what it does:

```java
public class MyTransformer implements IModelTransformer<MyModel>, IObservableTransformer {

    private ITransformationObserver observer;

    @Override
    public void setObserver(ITransformationObserver observer) {
        this.observer = observer; // null: nobody wants to know
    }

    // Inside the transformation, after an element was created
    private void report(String name) {
        if (observer != null) {
            observer.elementAdded(name);
        }
    }

    // ...
}
```

|Method of the observer|Call it when|Counts for|
|----------------------|------------|----------|
|`elementAdded(name)`|a new element is in the target model|`expectedDiff`|
|`elementSplit(name)`|one element of the source model needs several elements in the target model|`complexity`|
|`constraintAdded(name)`|a constraint was added that the source model does not have|`complexity`|

The command `benchmark` sets the observer before the transformation and removes it afterwards. Today, only the Kconfig plugin reports something, for UVL to Kconfig with the strategy `ONE_WAY`.

The observer is not only for measuring: every Java program can use it to see what happens. The program `Observe` in [TraVarT-Example](https://github.com/transforming-variability-artifacts/TraVarT-Example) shows this.

## Measure Something New

This does not belong into a plugin, so that it works for all languages:

1. Implement `IBenchmark`. It is an observer too, and its method `transformed` gets the sizes and the time.
2. Write the name of the class into the file `META-INF/services/at.jku.cps.travart.core.benchmarking.IBenchmark`.

Then the name from `getId()` works with the option `--benchmark`. `TransformationTimeBenchmark` is a short example.
