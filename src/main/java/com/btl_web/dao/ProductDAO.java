package com.btl_web.dao;

import com.btl_web.model.DbSupport;
import com.btl_web.model.Product;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.servlet.ServletContext;

public class ProductDAO {
    private volatile boolean schemaInitialized = false;

    public List<Product> all(ServletContext context) throws SQLException {
        return findByBranch(context, null);
    }

    public List<Product> findByBranch(ServletContext context, String branchId) throws SQLException {
        initSchemaIfNeeded();
        String sql = "SELECT id, name, group_name, segment, size, color, price, image, branch_id "
                + "FROM shop_product";
        boolean filterByBranch = branchId != null && !branchId.trim().isEmpty();
        if (filterByBranch) {
            sql += " WHERE branch_id = ? OR branch_id IS NULL";
        }
        sql += " ORDER BY id";

        List<Product> products = new ArrayList<>();
        try (Connection connection = DbSupport.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            if (filterByBranch) {
                statement.setString(1, branchId.trim());
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    products.add(new Product(
                            resultSet.getString("id"),
                            resultSet.getString("name"),
                            resultSet.getString("group_name"),
                            resultSet.getString("segment"),
                            resultSet.getString("size"),
                            resultSet.getString("color"),
                            resultSet.getBigDecimal("price"),
                            resultSet.getString("image"),
                            resultSet.getString("branch_id")));
                }
            }
        }
        return Collections.unmodifiableList(products);
    }

    public Product findById(ServletContext context, String id) throws SQLException {
        initSchemaIfNeeded();
        String sql = "SELECT id, name, group_name, segment, size, color, price, image, branch_id "
                + "FROM shop_product WHERE id = ?";
        try (Connection connection = DbSupport.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return null;
                }
                return new Product(
                        resultSet.getString("id"),
                        resultSet.getString("name"),
                        resultSet.getString("group_name"),
                        resultSet.getString("segment"),
                        resultSet.getString("size"),
                        resultSet.getString("color"),
                        resultSet.getBigDecimal("price"),
                        resultSet.getString("image"),
                        resultSet.getString("branch_id"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Không thể tìm sản phẩm theo mã từ CSDL.", e);
        }
    }

    // Đồng bộ giảm tồn kho sản phẩm khi đơn đã giao thành công
    public static void decreaseStockForDeliveredOrder(
            Connection connection,
            String orderId,
            String branchId) throws SQLException {
        String loadItemsSql = "SELECT oi.product_id, oi.quantity "
                + "FROM order_items oi "
                + "JOIN orders o ON o.order_id = oi.order_id "
                + "WHERE oi.order_id = ? AND o.branch_id = ?";
        String updateStockSql = "UPDATE shop_product "
                + "SET stock_quantity = COALESCE(stock_quantity, 0) - ? "
                + "WHERE id = ? AND (branch_id = ? OR branch_id IS NULL) AND COALESCE(stock_quantity, 0) >= ?";

        try (PreparedStatement loadStatement = connection.prepareStatement(loadItemsSql);
                PreparedStatement stockStatement = connection.prepareStatement(updateStockSql)) {
            loadStatement.setString(1, orderId);
            loadStatement.setString(2, branchId);
            try (ResultSet resultSet = loadStatement.executeQuery()) {
                while (resultSet.next()) {
                    int quantity = resultSet.getInt("quantity");
                    String productId = resultSet.getString("product_id");

                    stockStatement.setInt(1, quantity);
                    stockStatement.setString(2, productId);
                    stockStatement.setString(3, branchId);
                    stockStatement.setInt(4, quantity);

                    int updatedRows = stockStatement.executeUpdate();
                    if (updatedRows == 0) {
                        throw new IllegalArgumentException("Sản phẩm " + productId + " không đủ tồn kho để đồng bộ khi đơn đã giao.");
                    }
                }
            }
        }
    }

    public static void decreaseStockForDeliveredOrder(ServletContext context, String orderId, String branchId) {
        try (Connection connection = DbSupport.getConnection()) {
            connection.setAutoCommit(false);
            try {
                decreaseStockForDeliveredOrder(connection, orderId, branchId);
                connection.commit();
            } catch (Exception e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // ignore rollback failure and rethrow original problem
                }
                throw new IllegalStateException("Lỗi hệ thống: Không thể đồng bộ tồn kho sản phẩm khi đơn đã giao.", e);
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lỗi hệ thống: Không thể đồng bộ tồn kho sản phẩm khi đơn đã giao.", e);
        }
    }

    private synchronized void initSchemaIfNeeded() throws SQLException {
        if (schemaInitialized) {
            return;
        }

        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Không tìm thấy PostgreSQL JDBC driver.", e);
        }

        String createTableSql = "CREATE TABLE IF NOT EXISTS shop_product ("
                + "id TEXT PRIMARY KEY,"
                + "name TEXT NOT NULL,"
                + "group_name TEXT NOT NULL,"
                + "segment TEXT NOT NULL,"
                + "size TEXT NOT NULL,"
                + "color TEXT NOT NULL,"
                + "price NUMERIC(14, 2) NOT NULL,"
                + "image TEXT,"
                + "branch_id TEXT,"
                + "stock_quantity INTEGER NOT NULL DEFAULT 0)";

        try (Connection connection = DbSupport.getConnection();
                PreparedStatement statement = connection.prepareStatement(createTableSql)) {
            statement.executeUpdate();
            schemaInitialized = true;
        } catch (SQLException e) {
            throw new IllegalStateException("Không thể khởi tạo bảng shop_product.", e);
        }
    }
}