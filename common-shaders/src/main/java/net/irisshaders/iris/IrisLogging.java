package net.irisshaders.iris;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;

public class IrisLogging {
    public static final IrisLogging IRIS_LOGGER = new IrisLogging(IrisConstants.MODNAME);
    public static final boolean VERBOSE = Boolean.getBoolean("voxtavium.verboseShaderLogging");

	public static boolean ENABLE_SPAM = false; // FabricLoader.getInstance().isDevelopmentEnvironment();
    public static final Marker FATAL_MARKER = MarkerManager.getMarker("FATAL");

	private final Logger logger;

	private IrisLogging(String loggerName) {
        this.logger = LogManager.getLogger(loggerName);
	}

	public void fatal(String fatal) {
		this.logger.error(FATAL_MARKER, fatal);
	}

	public void fatal(String fatal, Throwable t) {
		this.logger.error(FATAL_MARKER, fatal, t);
	}

	public void error(String error) {
		this.logger.error(error);
	}

	public void error(String error, Object... o) {
		this.logger.error(error, o);
	}

	public void error(String error, Throwable t) {
		this.logger.error(error, t);
	}

	public void warn(String warning) {
		if (VERBOSE) this.logger.warn(warning);
	}

	public void warn(String warning, Object... object) {
		if (VERBOSE) this.logger.warn(warning, object);
	}

	public void warn(String warning, Throwable t) {
		if (VERBOSE) this.logger.warn(warning, t);
	}

	public void warn(Throwable o) {
		if (VERBOSE) this.logger.warn("", o);
	}

	public void info(String info) {
		if (VERBOSE) this.logger.info(info);
	}

	public void info(String info, Object... o) {
		if (VERBOSE) this.logger.info(info, o);
	}

	public void debug(String debug) {
		if (VERBOSE) this.logger.debug(debug);
	}

	public void debug(String debug, Throwable t) {
		if (VERBOSE) this.logger.debug(debug, t);
	}
}
