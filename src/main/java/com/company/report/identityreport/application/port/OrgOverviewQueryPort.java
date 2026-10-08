package com.company.report.identityreport.application.port;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.identityreport.domain.OrgOverview;

import java.time.LocalDate;
import java.util.List;

public interface OrgOverviewQueryPort {

    /**
     * Organizations of {@code day} whose root tenant lies inside {@code filter} (under it, or exactly it for
     * SELF_ONLY). Organizations without a root tenant only when the filter is a whole country with descendants.
     */
    List<OrgOverview> findByDate(LocalDate day, ScopeFilter filter);
}
