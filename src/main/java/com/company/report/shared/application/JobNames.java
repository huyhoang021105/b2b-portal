package com.company.report.shared.application;

/**
 * job_name values written to ops.job_run_log by the J1 daily jobs (decision 008). Kept in the shared
 * kernel because a job of one context checks the runs of another (org snapshot needs the vehicle
 * snapshot of the same day), and that check must not make identityreport depend on fleet.
 */
public final class JobNames {

    public static final String DIM_TENANT_REFRESH = "dim_tenant_refresh";
    public static final String FLEET_VEHICLE_SNAPSHOT = "fleet_vehicle_snapshot";
    public static final String FLEET_DAILY_ROLLUP = "fleet_daily_rollup";
    public static final String ORG_DAILY_SNAPSHOT = "org_daily_snapshot";
    public static final String USER_DAILY_SNAPSHOT = "user_daily_snapshot";

    private JobNames() {
    }
}
