package tara.apps.util;


public interface StatisticsListener {

	void statisticsIntervalResult(int resultIndex, int eventCount, float eventValueAverage, long eventValueMin, long eventValueMax);

	void statisticsStartedResult();

	void statisticsOverallResult(int nrOfIntervals, int eventCount, float eventCountAverage, float eventValueAverage);

}
