package tara.apps.rezk;

import tara.apps.rezk.datatree.REZKCachedDataTree;
import tara.apps.rezk.datatree.REZKSQLiteDataTree;

public class REZKTestServerSqlite extends REZKTestServer {
	public REZKTestServerSqlite() {
		super(new REZKCachedDataTree(new REZKSQLiteDataTree(":memory:")));

//		super(new REZKCachedDataTree(new REZKSQLiteDataTree("/tmp/rezk"
//				+ REFITTime.currentTimeMillis.getAsLong() + "_" + new Random().nextInt(Integer.MAX_VALUE) + ".db")));
	}
}
