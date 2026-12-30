package at.jku.cps.travart.core.transformation;

import java.time.Instant;
import java.util.Objects;

import org.slf4j.event.Level;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;

import at.jku.cps.travart.core.benchmarking.AdditionalConstraintEvent;
import at.jku.cps.travart.core.benchmarking.IEmitting;
import at.jku.cps.travart.core.benchmarking.MuteEvent;
import at.jku.cps.travart.core.benchmarking.NewFeatureEvent;
import at.jku.cps.travart.core.benchmarking.OneToNTransformationEvent;
import at.jku.cps.travart.core.benchmarking.UnmuteEvent;
import at.jku.cps.travart.core.common.IModelTransformer;
import at.jku.cps.travart.core.common.IObservableTransformer;
import at.jku.cps.travart.core.common.IStatistics;
import at.jku.cps.travart.core.common.ITransformationObserver;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import de.vill.model.FeatureModel;

/**
 * The old way to tell what a transformer does, with events. It stays until all
 * plugins use {@link IObservableTransformer}, and passes the events on to the
 * {@link ITransformationObserver}.
 *
 * @param <T> the type of the models
 */
public abstract class AbstractBenchmarkingTransformer<T>
		implements
			IEmitting,
			IModelTransformer<T>,
			IObservableTransformer {

	protected EventBus bus;
	protected Level verbosity;

	@Override
	final public FeatureModel transform(T model, String modelName,
			STRATEGY strategy, boolean intermediate)
			throws NotSupportedVariabilityTypeException {
		return transformInner(model, modelName, strategy);
	}

	@Override
	final public T transform(FeatureModel model, String modelName,
			STRATEGY strategy, boolean intermediate)
			throws NotSupportedVariabilityTypeException {
		return transformInner(model, modelName, strategy);
	}

	@Override
	public void setObserver(ITransformationObserver observer) {
		if (observer == null) {
			bus = null;
			return;
		}
		bus = new EventBus();
		bus.register(new Events(observer));
		verbosity = Level.TRACE;
	}

	/** Passes the events on to an observer. */
	private static final class Events {

		private final ITransformationObserver observer;

		private Events(ITransformationObserver observer) {
			this.observer = observer;
		}

		@Subscribe
		private void on(NewFeatureEvent event) {
			observer.elementAdded(event.getDetails());
		}

		@Subscribe
		private void on(OneToNTransformationEvent event) {
			observer.elementSplit(event.getDetails());
		}

		@Subscribe
		private void on(AdditionalConstraintEvent event) {
			for (int i = 0; i < event.getFactor(); i++) {
				observer.constraintAdded(event.getDetails());
			}
		}
	}

	public abstract T transformInner(FeatureModel model, String modelName,
			STRATEGY strategy) throws NotSupportedVariabilityTypeException;

	public abstract FeatureModel transformInner(T model, String modelName,
			STRATEGY strategy) throws NotSupportedVariabilityTypeException;

	@Override
	public void setBus(EventBus bus) {
		this.bus = bus;
	}

	@Override
	public EventBus getBus() {
		return bus;
	}

	@Override
	public void setVerbosity(Level level) {
		this.verbosity = level;
	}

	@Override
	public Level getVerbosity() {
		return verbosity;
	}

	@Override
	public void triggerUnmuteEvent() {
		if (Objects.nonNull(bus)) {
			bus.post(new UnmuteEvent(Instant.now(), "", this.hashCode()));
		}
	}

	@Override
	public void triggerMuteEvent() {
		if (Objects.nonNull(bus)) {
			bus.post(new MuteEvent(Instant.now(), "", this.hashCode()));
		}
	}

	public abstract IStatistics<T> getTargetStatistics();

}
