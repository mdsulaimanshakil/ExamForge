package com.examforge.result.export.adapter;

import java.util.List;
import java.util.Map;

/**
 * GoF Adapter target interface decoupling report layouts from concrete CSV or PDF rendering
 * libraries.
 */
public interface TabularReportWriter {

    void writeTitle(String title, String subtitle);

    void writeKpiSummary(Map<String, String> kpis);

    void writeTable(List<String> headers, List<List<String>> rows);

    byte[] finish();
}

