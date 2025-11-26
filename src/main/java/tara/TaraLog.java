package tara;

public class TaraLog {

	// 0: Only Errors
	// 1: Warnings
	// 2: Information
	// 3: Debug
	private static final int DEBUG = 1;

	public static void error(Object c, String s) {
		synchronized (TaraLog.class) {
			System.out.println("[" + System.currentTimeMillis() + "|ERRO] " + c + " " + s);
		}
	}

	@SuppressWarnings("unused")
	public static void warning(Object c, String s) {
		if (DEBUG > 0) {
			synchronized (TaraLog.class) {
				System.out.println("[" + System.currentTimeMillis() + "|WARN] " + c + " " + s);
			}
		}
	}
	
	@SuppressWarnings("unused")
	public static void info(Object c, String s) {
		if (DEBUG > 1) {
			synchronized (TaraLog.class) {
				System.out.println("[" + System.currentTimeMillis() + "|INFO] " + c + " " + s);
			}
		}
	}
	
	@SuppressWarnings("unused")
	public static void debug(Object c, String s) {
		if (DEBUG > 2) {
			synchronized (TaraLog.class) {
				System.out.println("[" + System.currentTimeMillis() + "|DEBG] " + c + " " + s);
			}
		}
	}

	public static void plain(String s) {
		synchronized (TaraLog.class) {
			System.out.println(s);
		}
	}
	
}
