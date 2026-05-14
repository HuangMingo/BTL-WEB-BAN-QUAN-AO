package com.btl_web.dao;

import com.btl_web.model.DbSupport;
import com.btl_web.model.OrderStore;
import com.btl_web.model.OrderStore.OrderLine;
import com.btl_web.model.User;

import javax.servlet.ServletContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class OrderStoreDAO {
    public static OrderStore.Order createOrder(
            ServletContext servletContext,
            User user,
            String branchId,
            List<OrderLine> lines,
            BigDecimal subtotal,
            BigDecimal discountRate,
            String memberTier) {
        String orderId = UUID.randomUUID().toString();
        LocalDateTime createdAt = LocalDateTime.now();

        BigDecimal normalizedRate = discountRate == null ? BigDecimal.ZERO : discountRate;
        BigDecimal discountAmount = subtotal.multiply(normalizedRate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.subtract(discountAmount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        String insertOrderSql = "INSERT INTO orders ("
                + "order_id, username, branch_id, customer_name, shipping_address, status, "
                + "subtotal, discount_rate, discount_amount, member_tier_snapshot, total, created_at, updated_at"
                + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        String insertOrderItemSql = "INSERT INTO order_items (order_id, product_id, product_name, quantity, unit_price, line_total) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        String checkStockSql = "SELECT COALESCE(stock_quantity, 0) AS stock_quantity "
                + "FROM shop_product "
            + "WHERE id = ? AND (branch_id = ? OR branch_id IS NULL) "
                + "ORDER BY CASE WHEN branch_id = ? THEN 0 ELSE 1 END "
                + "LIMIT 1";

        try (Connection connection = DbSupport.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String finalBranchId = branchId != null && !branchId.trim().isEmpty() ? branchId.trim() : defaultBranchId(user.getBranchId());

                try (PreparedStatement stockStatement = connection.prepareStatement(checkStockSql)) {
                    for (OrderStore.OrderLine line : lines) {
                        stockStatement.setString(1, line.getProductId());
                        stockStatement.setString(2, finalBranchId);
                        stockStatement.setString(3, finalBranchId);
                        try (ResultSet resultSet = stockStatement.executeQuery()) {
                            if (!resultSet.next()) {
                                throw new IllegalArgumentException("Sản phẩm " + line.getProductId() + " không tồn tại hoặc không thuộc chi nhánh đã chọn.");
                            }
                            int availableStock = resultSet.getInt("stock_quantity");
                            if (line.getQuantity() > availableStock) {
                                throw new IllegalArgumentException("Sản phẩm " + line.getProductId() + " không đủ số lượng tồn kho.");
                            }
                        }
                    }
                }

                try (PreparedStatement orderStatement = connection.prepareStatement(insertOrderSql)) {
                    orderStatement.setString(1, orderId);
                    orderStatement.setString(2, user.getUsername());
                    orderStatement.setString(3, finalBranchId);
                    orderStatement.setString(4, user.getFullName());
                    orderStatement.setString(5, user.getDefaultShippingAddressSummary());
                    orderStatement.setString(6, OrderStore.OrderStatus.CHO_XAC_NHAN.name());
                    orderStatement.setBigDecimal(7, subtotal);
                    orderStatement.setBigDecimal(8, normalizedRate);
                    orderStatement.setBigDecimal(9, discountAmount);
                    orderStatement.setString(10, memberTier == null ? "STANDARD" : memberTier);
                    orderStatement.setBigDecimal(11, total);
                    orderStatement.setTimestamp(12, Timestamp.valueOf(createdAt));
                    orderStatement.setTimestamp(13, Timestamp.valueOf(createdAt));
                    orderStatement.executeUpdate();
                }
                try (PreparedStatement itemStatement = connection.prepareStatement(insertOrderItemSql)) {
                    for (OrderStore.OrderLine line : lines) {
                        itemStatement.setString(1, orderId);
                        itemStatement.setString(2, line.getProductId());
                        itemStatement.setString(3, line.getProductName());
                        itemStatement.setInt(4, line.getQuantity());
                        itemStatement.setBigDecimal(5, line.getUnitPrice());
                        itemStatement.setBigDecimal(6, line.getLineTotal());
                        itemStatement.addBatch();
                    }
                    itemStatement.executeBatch();
                }

                connection.commit();
            } catch (Exception ex) {
                try {
                    connection.rollback();
                } catch (SQLException r) {
                    // ignore rollback failure and propagate original
                }
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lỗi hệ thống: Không thể tạo đơn hàng.", e);
        }

        String finalBranchId = branchId != null && !branchId.trim().isEmpty() ? branchId.trim() : defaultBranchId(user.getBranchId());
        return new OrderStore.Order(
                orderId,
                user.getUsername(),
                finalBranchId,
                user.getFullName(),
                user.getDefaultShippingAddressSummary(),
                createdAt,
                subtotal,
                normalizedRate,
                discountAmount,
                memberTier == null ? "STANDARD" : memberTier,
                total,
                new ArrayList<>(lines),
                OrderStore.OrderStatus.CHO_XAC_NHAN);
    }

    public static List<OrderStore.Order> findByUsername(ServletContext servletContext, String username) {
        String sql = "SELECT o.order_id, o.username, o.branch_id, o.customer_name, o.shipping_address, o.created_at, "
                + "o.subtotal, o.discount_rate, o.discount_amount, o.member_tier_snapshot, o.total, o.status, "
                + "i.product_id, i.product_name, i.quantity, i.unit_price "
                + "FROM orders o LEFT JOIN order_items i ON i.order_id = o.order_id "
                + "WHERE o.username = ? ORDER BY o.created_at DESC, i.product_id ASC";

        Map<String, OrderStore.Order> orderMap = new LinkedHashMap<>();
        try (Connection connection = DbSupport.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String orderId = resultSet.getString("order_id");
                    OrderStore.Order order = orderMap.get(orderId);

                    if (order == null) {
                        Timestamp ts = resultSet.getTimestamp("created_at");
                        LocalDateTime dt = (ts == null) ? LocalDateTime.now() : ts.toLocalDateTime();

                        order = new OrderStore.Order(
                                orderId,
                                resultSet.getString("username"),
                                resultSet.getString("branch_id"),
                                resultSet.getString("customer_name"),
                                resultSet.getString("shipping_address"),
                                dt,
                                safeMoney(resultSet.getBigDecimal("subtotal")),
                                safeMoney(resultSet.getBigDecimal("discount_rate")),
                                safeMoney(resultSet.getBigDecimal("discount_amount")),
                                defaultText(resultSet.getString("member_tier_snapshot"), "STANDARD"),
                                safeMoney(resultSet.getBigDecimal("total")),
                                new ArrayList<>(),
                                parseStatus(resultSet.getString("status")));
                        orderMap.put(orderId, order);
                    }

                    String pId = resultSet.getString("product_id");
                    if (pId != null) {
                        order.getLines().add(new OrderStore.OrderLine(
                                pId,
                                resultSet.getString("product_name"),
                                resultSet.getInt("quantity"),
                                resultSet.getBigDecimal("unit_price")));
                    }
                }
            }
            return Collections.unmodifiableList(new ArrayList<>(orderMap.values()));
        } catch (SQLException e) {
            throw new IllegalStateException("Lỗi hệ thống: Không thể truy vấn đơn hàng.", e);
        }
    }

    public static List<OrderStore.Order> findByBranchId(ServletContext servletContext, String branchId, int limit) {
        String sql = "SELECT o.order_id, o.username, o.branch_id, o.customer_name, o.shipping_address, o.created_at, "
                + "o.subtotal, o.discount_rate, o.discount_amount, o.member_tier_snapshot, o.total, o.status, "
                + "i.product_id, i.product_name, i.quantity, i.unit_price "
                + "FROM orders o LEFT JOIN order_items i ON i.order_id = o.order_id "
                + "WHERE o.branch_id = ? ORDER BY o.created_at DESC, i.product_id ASC";

        Map<String, OrderStore.Order> orderMap = new LinkedHashMap<>();
        try (Connection connection = DbSupport.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, branchId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String orderId = resultSet.getString("order_id");
                    OrderStore.Order order = orderMap.get(orderId);

                    if (order == null) {
                        if (orderMap.size() >= Math.max(limit, 1)) {
                            break;
                        }
                        Timestamp ts = resultSet.getTimestamp("created_at");
                        LocalDateTime dt = (ts == null) ? LocalDateTime.now() : ts.toLocalDateTime();
                        order = new OrderStore.Order(
                                orderId,
                                resultSet.getString("username"),
                                resultSet.getString("branch_id"),
                                resultSet.getString("customer_name"),
                                resultSet.getString("shipping_address"),
                                dt,
                                safeMoney(resultSet.getBigDecimal("subtotal")),
                                safeMoney(resultSet.getBigDecimal("discount_rate")),
                                safeMoney(resultSet.getBigDecimal("discount_amount")),
                                defaultText(resultSet.getString("member_tier_snapshot"), "STANDARD"),
                                safeMoney(resultSet.getBigDecimal("total")),
                                new ArrayList<>(),
                                parseStatus(resultSet.getString("status")));
                        orderMap.put(orderId, order);
                    }

                    String pId = resultSet.getString("product_id");
                    if (pId != null) {
                        order.getLines().add(new OrderStore.OrderLine(
                                pId,
                                resultSet.getString("product_name"),
                                resultSet.getInt("quantity"),
                                resultSet.getBigDecimal("unit_price")));
                    }
                }
            }
            return Collections.unmodifiableList(new ArrayList<>(orderMap.values()));
        } catch (SQLException e) {
            throw new IllegalStateException("Lỗi hệ thống: Không thể truy vấn đơn hàng theo chi nhánh.", e);
        }
    }

    private static String defaultBranchId(String branchId) {
        if (branchId == null || branchId.trim().isEmpty()) {
            return "HQ";
        }
        return branchId;
    }

    private static BigDecimal safeMoney(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static String defaultText(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }
        return value;
    }

    private static OrderStore.OrderStatus parseStatus(String value) {
        if (value == null) {
            return OrderStore.OrderStatus.CHO_XAC_NHAN;
        }
        try {
            return OrderStore.OrderStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            return OrderStore.OrderStatus.CHO_XAC_NHAN;
        }
    }

    public static boolean updateStatusByBranch(
            ServletContext servletContext,
            String branchId,
            String orderId,
            OrderStore.OrderStatus fromStatus,
            OrderStore.OrderStatus toStatus) {
        String updateOrderSql = "UPDATE orders "
                + "SET status = ?, updated_at = NOW() "
                + "WHERE order_id = ? AND branch_id = ? AND status = ?";

        try (Connection connection = DbSupport.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int updatedRows;
                try (PreparedStatement statement = connection.prepareStatement(updateOrderSql)) {
                    statement.setString(1, toStatus.name());
                    statement.setString(2, orderId);
                    statement.setString(3, defaultBranchId(branchId));
                    statement.setString(4, fromStatus.name());
                    updatedRows = statement.executeUpdate();
                }

                if (updatedRows == 0) {
                    connection.rollback();
                    return false;
                }

                if (toStatus == OrderStore.OrderStatus.DA_GIAO) {
                    ProductDAO.decreaseStockForDeliveredOrder(connection, orderId, defaultBranchId(branchId));
                }

                connection.commit();
                return true;
            } catch (Exception e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // ignore rollback failure and propagate original error
                }
                throw new IllegalStateException("Lỗi hệ thống: Không thể cập nhật trạng thái đơn hàng.", e);
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lỗi hệ thống: Không thể cập nhật trạng thái đơn hàng.", e);
        }
    }

    /**
     * Update order status ensuring the order belongs to the given branch.
     * Throws IllegalArgumentException if no row was updated (order not found or branch mismatch).
     */
    public static void updateStatusByBranch(ServletContext servletContext, String orderId, String branchId, OrderStore.OrderStatus status) {
        String sql = "UPDATE orders SET status = ?, updated_at = NOW() WHERE order_id = ? AND branch_id = ?";
        try (Connection connection = DbSupport.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status == null ? OrderStore.OrderStatus.CHO_XAC_NHAN.name() : status.name());
            statement.setString(2, orderId);
            statement.setString(3, branchId);
            int updated = statement.executeUpdate();
            if (updated == 0) {
                throw new IllegalArgumentException("Không thể cập nhật trạng thái: đơn hàng không tồn tại hoặc không thuộc chi nhánh.");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lỗi hệ thống: Không thể cập nhật trạng thái đơn hàng.", e);
        }
    }

    public static String findUsernameByOrderId(ServletContext servletContext, String orderId) {
        String sql = "SELECT username FROM orders WHERE order_id = ?";
        try (Connection connection = DbSupport.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, orderId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return null;
                }
                return resultSet.getString("username");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Lỗi hệ thống: Không thể tìm người đặt hàng.", e);
        }
    }
}
