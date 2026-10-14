package com.company.report.alerting.domain;

/** Explicit sample gates: empty traffic and an unbuilt telemetry dataset never mean healthy zero. */
public final class J2AlertConditions {
    private J2AlertConditions() {}
    public static Signal errorRate(long requests,long errors) {
        if(requests<100) return Signal.LOW_SAMPLE;
        return errors >= Math.ceil(requests * 0.05) ? Signal.BREACH : Signal.OK;
    }
    public static Signal latency(long requests,Double p95) {
        if(requests<100) return Signal.LOW_SAMPLE;
        if(p95==null) return Signal.ABSENT;
        return p95>500 ? Signal.BREACH : Signal.OK;
    }
    public static Signal missing(long vehicles,long missing,boolean built) {
        if(!built) return Signal.ABSENT;
        if(vehicles<20) return Signal.LOW_SAMPLE;
        return missing >= Math.ceil(vehicles * 0.20) ? Signal.BREACH : Signal.OK;
    }
    public static Signal overdue(boolean active,boolean pastDue) {
        return active && pastDue ? Signal.BREACH : Signal.OK;
    }
}
