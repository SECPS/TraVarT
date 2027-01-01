package at.jku.cps.travart.core.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.config.Configurator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the command line shows with and without the option <code>-v</code>. */
class LoggingTest {

    @BeforeEach
    @AfterEach
    void readConfigurationAgain() {
        Configurator.reconfigure();
    }

    private Level levelAfter(String... arguments) {
        assertEquals(0, TraVarTCommand.createCommandLine().execute(arguments));
        return LogManager.getRootLogger().getLevel();
    }

    @Test
    void warningsAreAlwaysShown() {
        assertEquals(Level.WARN, levelAfter("plugin"));
    }

    @Test
    void verboseShowsEverything() {
        assertEquals(Level.DEBUG, levelAfter("plugin", "-v"));
    }
}
