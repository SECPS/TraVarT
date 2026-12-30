package at.jku.cps.travart.core.cli;

import java.util.concurrent.Callable;

/**
 * Adds a command to the command line, for example the command
 * <code>measure</code> of <code>travart-measurement</code>. The class needs the
 * annotation {@link picocli.CommandLine.Command} and an entry in
 * <code>META-INF/services</code>.
 */
public interface ICommandExtension extends Callable<Integer> {
}
