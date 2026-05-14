<%@page import="com.btl_web.model.OrderStore"%>
<%@page import="java.math.BigDecimal"%>
<%@page import="com.btl_web.controller.CartServlet"%>
<%@page import="com.btl_web.model.User"%>
<%@page import="java.util.List"%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%
    // Lưu ý: Luôn lấy danh sách sản phẩm từ session với kiểu List<OrderStore.OrderLine>.
    // Điều này đồng bộ với CartServlet và OrderReviewServlet, tránh lỗi ép kiểu.
    User currentUser = (User) session.getAttribute("currentUser");
    if (currentUser == null) {
        response.sendRedirect(request.getContextPath() + "/auth/login");
        return;
    }
    List<OrderStore.OrderLine> lines = (List<OrderStore.OrderLine>) session.getAttribute("cartItems");
    if (lines == null) {
        lines = java.util.Collections.emptyList();
    }
    String shippingAddress = currentUser.getDefaultShippingAddressSummary();
    String branchId = (String) session.getAttribute("selectedBranchId");
    String membershipTier = currentUser.getMembershipTier();
    java.math.BigDecimal subtotal = java.math.BigDecimal.ZERO;
    for (OrderStore.OrderLine line : lines) {
        subtotal = subtotal.add(line.getUnitPrice().multiply(new java.math.BigDecimal(line.getQuantity())));
    }
    BigDecimal discountRate = currentUser.getMembershipDiscountRate();
    BigDecimal discountAmount = subtotal.multiply(discountRate).setScale(2, java.math.RoundingMode.HALF_UP);
    BigDecimal total = subtotal.subtract(discountAmount).max(java.math.BigDecimal.ZERO).setScale(2, java.math.RoundingMode.HALF_UP);
%>
<!DOCTYPE html>
<html>
    <head>
        <meta charset="UTF-8">
        <title>Xác nhận đơn hàng</title>
        <style>
            body {
                font-family: "Plus Jakarta Sans", sans-serif;
                background: #f8f8f8;
                margin: 0;
                padding: 0;
            }
            .container {
                max-width: 700px;
                margin: 30px auto;
                background: #fff;
                border-radius: 12px;
                box-shadow: 0 8px 24px rgba(0,0,0,0.07);
                padding: 28px;
            }
            h1 {
                font-size: 1.3rem;
                margin-bottom: 18px;
            }
            table {
                width: 100%;
                border-collapse: collapse;
                margin-bottom: 18px;
            }
            th, td {
                border-bottom: 1px solid #e4ebe6;
                padding: 8px 6px;
                text-align: left;
            }
            th {
                background: #f6f9f8;
                font-size: 0.9rem;
            }
            .meta {
                color: #667976;
                font-size: 0.97rem;
                margin-bottom: 6px;
            }
            .total {
                font-weight: 700;
                font-size: 1.1rem;
                color: #0d6c63;
            }
            .actions {
                margin-top: 18px;
            }
            .btn {
                padding: 10px 22px;
                border: none;
                border-radius: 8px;
                background: #0d6c63;
                color: #fff;
                font-weight: 600;
                font-size: 1rem;
                cursor: pointer;
            }
            .btn.cancel {
                background: #aaa;
                margin-left: 10px;
            }
        </style>
    </head>
    <body>
        <div class="container">
            <h1>Xác nhận đơn hàng</h1>
            <div class="meta">Khách: <strong><%= currentUser.getFullName()%></strong></div>
            <div class="meta">Chi nhánh xử lý: <strong><%= branchId%></strong></div>
            <div class="meta">Địa chỉ nhận: <strong><%= shippingAddress%></strong></div>
            <div class="meta">Hạng thành viên: <strong><%= membershipTier%></strong></div>
            <table>
                <thead>
                    <tr>
                        <th>Mã SP</th>
                        <th>Tên SP</th>
                        <th>SL</th>
                        <th>Đơn giá</th>
                        <th>Thành tiền</th>
                    </tr>
                </thead>
                <tbody>
                    <% for (OrderStore.OrderLine line : lines) {%>
                    <tr>
                        <td><%= line.getProductId()%></td>
                        <td><%= line.getProductName()%></td>
                        <td><%= line.getQuantity()%></td>
                        <td><%= line.getUnitPrice().toPlainString()%> VND</td>
                        <td><%= line.getUnitPrice().multiply(new java.math.BigDecimal(line.getQuantity())).toPlainString()%> VND</td>
                    </tr>
                    <% }%>
                </tbody>
            </table>
            <div class="meta">Tạm tính: <%= subtotal.toPlainString()%> VND</div>
            <div class="meta">Giảm giá (<%= discountRate.multiply(new java.math.BigDecimal("100")).stripTrailingZeros().toPlainString()%>%): -<%= discountAmount.toPlainString()%> VND</div>
            <div class="total">Tổng đơn: <%= total.toPlainString()%> VND</div>
            <form method="post" action="<%= request.getContextPath()%>/order-review">
                <div class="actions">
                    <button type="submit" class="btn">Xác nhận đặt hàng</button>
                    <a href="<%= request.getContextPath()%>/cart" class="btn cancel">Quay lại giỏ hàng</a>
                </div>
            </form>
        </div>
    </body>
</html>
