package com.btl_web.controller;

import com.btl_web.dao.UserDAO;
import com.btl_web.model.ClothingStore;
import com.btl_web.model.User;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.math.BigDecimal;

@WebServlet("/clothes/update")
public class ClothingUpdateServlet extends HttpServlet {
    private UserDAO userDAO = new UserDAO();

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        request.setCharacterEncoding("UTF-8");

        HttpSession session = request.getSession();
        User currentUser = (User) session.getAttribute("currentUser");
        
        if (!userDAO.isAdmin(currentUser)) {
            session.setAttribute("authError", "Unauthorized");
            response.sendRedirect(request.getContextPath() + "/auth/login");
            return;
        }

        String productCode = request.getParameter("productCode");
        String name = request.getParameter("name");
        String category = request.getParameter("category");
        String size = request.getParameter("size");
        String color = request.getParameter("color");
        String priceStr = request.getParameter("price");
        String stockStr = request.getParameter("stockQuantity");

        if (productCode == null || productCode.isEmpty() || name == null || name.isEmpty()) {
            session.setAttribute("formError", "Các trường bắt buộc đang trống");
            response.sendRedirect(request.getContextPath() + "/addproducts");
            return;
        }

        try {
            BigDecimal price = new BigDecimal(priceStr);
            int stock = Integer.parseInt(stockStr);
            ClothingStore.update(productCode, name, category, size, color, price, stock);
            session.setAttribute("successMessage", "Cập nhật sản phẩm thành công");
        } catch (NumberFormatException e) {
            session.setAttribute("formError", "Giá và số lượng phải là số hợp lệ");
            response.sendRedirect(request.getContextPath() + "/addproducts");
            return;
        } catch (IllegalStateException e) {
            session.setAttribute("formError", "Lỗi kết nối CSDL: " + e.getMessage());
            response.sendRedirect(request.getContextPath() + "/addproducts");
            return;
        } catch (Exception e) {
            session.setAttribute("formError", "Lỗi cập nhật sản phẩm: " + e.getMessage());
            response.sendRedirect(request.getContextPath() + "/addproducts");
            return;
        }

        response.sendRedirect(request.getContextPath() + "/addproducts");
    }
}
