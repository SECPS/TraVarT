package at.jku.cps.travart.core.common;

/**
 * An {@link IModelTransformer} can implement this interface to tell what it does
 * during a transformation. This is optional.
 */
public interface IObservableTransformer {

    /**
     * Sets who is told about the next transformations.
     *
     * @param observer the observer, or null for none
     */
    void setObserver(ITransformationObserver observer);
}
