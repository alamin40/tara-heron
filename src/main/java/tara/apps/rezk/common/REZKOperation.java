package tara.apps.rezk.common;


public enum REZKOperation {

	CREATE,
	DELETE,
	EXISTS,
	GET_CHILDREN,
	GET_DATA,
	SET_DATA,
	INCREMENT,
	DEQUEUE;


	public static final REZKOperation[] values = values();

}
