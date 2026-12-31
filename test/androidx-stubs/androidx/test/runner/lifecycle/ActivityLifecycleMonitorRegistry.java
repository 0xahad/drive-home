package androidx.test.runner.lifecycle;
public class ActivityLifecycleMonitorRegistry{static ActivityLifecycleMonitor i;public static ActivityLifecycleMonitor getInstance(){return i;}public static void registerInstance(ActivityLifecycleMonitor m){i=m;}}
