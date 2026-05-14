package com.btl_web.controller;

import com.btl_web.dao.CartDAO;
import com.btl_web.dao.OrderStoreDAO;
import com.btl_web.model.User;
import com.btl_web.model.OrderStore;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Servlet xác nhận đơn hàng. Lưu ý: Luôn lấy danh sách sản phẩm từ session với
 * kiểu List<OrderStore.OrderLine>. Điều này đồng bộ với CartServlet và
 * order-review.jsp, tránh lỗi ép kiểu.
 */
@WebServlet("/order-review")
public class OrderReviewServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        // Chỉ forward sang trang xác nhận, dữ liệu đã có trong session
        request.getRequestDispatcher("/order-review.jsp").forward(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        HttpSession session = request.getSession();
        User user = (User) session.getAttribute("currentUser");
        @SuppressWarnings("unchecked")
        List<OrderStore.OrderLine> lines = (List<OrderStore.OrderLine>) session.getAttribute("cartItems");
        String branchId = (String) session.getAttribute("selectedBranchId");
        if (user == null || lines == null || lines.isEmpty()) {
            response.sendRedirect(request.getContextPath() + "/cart");
            return;
        }

        // Tính toán lại các giá trị đơn hàng
        BigDecimal subtotal = BigDecimal.ZERO;
        for (OrderStore.OrderLine line : lines) {
            subtotal = subtotal.add(line.getUnitPrice().multiply(BigDecimal.valueOf(line.getQuantity())));
        }
        BigDecimal discountRate = user.getMembershipDiscountRate();
        BigDecimal discountAmount = subtotal.multiply(discountRate).setScale(2, BigDecimal.ROUND_HALF_UP);
        BigDecimal total = subtotal.subtract(discountAmount).max(BigDecimal.ZERO).setScale(2, BigDecimal.ROUND_HALF_UP);

        // Tạo đơn hàng
        try {
            OrderStoreDAO.createOrder(
                getServletContext(),
                user,
                branchId,
                lines,
                subtotal,
                discountRate,
                user.getMembershipTier()
            );
        } catch (Exception ex) {
            // Nếu lỗi (ví dụ: không đủ tồn kho), giữ giỏ hàng và hiển thị lỗi
            session.setAttribute("shopError", "Không thể tạo đơn hàng: " + ex.getMessage());
            response.sendRedirect(request.getContextPath() + "/cart");
            return;
        }
        CartDAO cartDAO = new CartDAO();
        // Xóa các sản phẩm đã đặt khỏi giỏ hàng trong CSDL
        List<String> orderedProductIds = new java.util.ArrayList<>();
        for (OrderStore.OrderLine line : lines) {
            orderedProductIds.add(line.getProductId());
        }
        cartDAO.removeItems(getServletContext(), user.getUsername(), orderedProductIds);

        // Xóa giỏ hàng trong session
        session.removeAttribute("cartItems");

        // Cập nhật hạng thành viên trong DB và tải lại thông tin người dùng
        com.btl_web.dao.UserDAO.refreshMembership(getServletContext(), user.getUsername());
        com.btl_web.dao.UserDAO userDAO = new com.btl_web.dao.UserDAO();
        User latestUser = userDAO.findByUsername(getServletContext(), user.getUsername());
        if (latestUser != null) {
            session.setAttribute("currentUser", latestUser);
        }

        // Chuyển hướng sang trang danh sách đơn hàng
        response.sendRedirect(request.getContextPath() + "/orders");
    }
}
