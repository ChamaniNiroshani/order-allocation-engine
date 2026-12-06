package com.chamani.order_allocation_engine.demo;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * Puts the warehouse demo data back to how the dev seed (db/seed) defines it. It runs that same script, so there is one
 * definition of the demo data, and its expiry dates are counted from today again (the seed is relative to the day it runs).
 *
 * Only warehouses, batches and the fulfilment orders that took stock from them are touched. Inventory items and direct or
 * checkout orders are left alone: they have no demo data to go back to.
 */
@Service
@ConditionalOnProperty(prefix = "demo", name = "enabled", havingValue = "true")
public class DemoDataService {

    static final String SEED_SCRIPT = "db/seed/R__dev_seed_warehouses.sql";

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public DemoDataService(DataSource dataSource, JdbcTemplate jdbc) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
    }

    /** One transaction: either everything is back to the seed, or nothing changed. */
    @Transactional
    public DemoResetResponse reset() {
        // children before parents: a fulfilment line points at a batch and a warehouse
        jdbc.update("DELETE FROM fulfilment_line");
        jdbc.update("DELETE FROM fulfilment_order");
        // a key that belongs to a deleted order would make a retry look like a replay of an order that no longer exists
        jdbc.update("DELETE FROM idempotency_key WHERE flow = 'FULFILMENT'");
        jdbc.update("DELETE FROM inventory_batch");
        jdbc.update("DELETE FROM warehouse");

        Resource seed = new ClassPathResource(SEED_SCRIPT);
        Connection connection = DataSourceUtils.getConnection(dataSource);      // the transaction's own connection
        try {
            ScriptUtils.executeSqlScript(connection, seed);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }

        return new DemoResetResponse(
                jdbc.queryForObject("SELECT count(*) FROM warehouse", Integer.class),
                jdbc.queryForObject("SELECT count(*) FROM inventory_batch", Integer.class));
    }
}
