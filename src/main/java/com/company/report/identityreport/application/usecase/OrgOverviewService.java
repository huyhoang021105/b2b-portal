package com.company.report.identityreport.application.usecase;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.application.port.OrgOverviewQueryPort;
import com.company.report.identityreport.domain.OrgOverview;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** GET /reports/org-overview: organizations of one day visible through the caller's scope filter. */
public class OrgOverviewService {

    private final OrgOverviewQueryPort queryPort;

    public OrgOverviewService(OrgOverviewQueryPort queryPort) {
        this.queryPort = Objects.requireNonNull(queryPort, "queryPort must not be null");
    }

    public List<OrgOverview> overview(LocalDate day, ScopeFilter filter) {
        return queryPort.findByDate(Objects.requireNonNull(day), Objects.requireNonNull(filter));
    }
}
