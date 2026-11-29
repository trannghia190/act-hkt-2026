package com.act.pulse.common.security;

import com.act.pulse.modules.auth.repository.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Lọc xác thực Bearer token cho mọi endpoint (trừ endpoint public).
 * <p>Business (docs/01 §3.2): token phải là JWT thật, verify được, và URL ngoài phạm vi
 * quyền phải trả 403 — không phải 404.</p>
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        // Ưu tiên X-Auth-Token để không đụng Authorization (có thể do tunnel như
        // ngrok basic auth sử dụng) — vẫn chấp nhận Bearer cho client cũ.
        String token = request.getHeader("X-Auth-Token");
        if (token == null || token.isBlank()) {
            String header = request.getHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) token = header.substring(7);
        }
        if (token != null && !token.isBlank()
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            Claims claims = jwtService.parse(token);
            // Chỉ access token mới được xác thực. Refresh token (typ=refresh) bị từ
            // chối để không dùng được như access token trong 7 ngày.
            if (claims != null && jwtService.isAccessToken(claims)) {
                if (jwtService.isForceChangePassword(claims) && !forceChangeAllowed(request)) {
                    writeError(response, HttpServletResponse.SC_FORBIDDEN,
                            "Vui lòng đổi mật khẩu trước khi tiếp tục sử dụng hệ thống.");
                    return;
                }
                UUID userId = jwtService.getUserId(claims);
                String employeeCode = jwtService.getEmployeeCode(claims);
                String role = jwtService.getRole(claims);
                if (userId != null) {
                    // Chặn TỨC THÌ: token hợp lệ về chữ ký nhưng tài khoản đã bị xóa cứng (401)
                    // hoặc bị vô hiệu hóa / tạm khóa (403) — không đợi access token hết hạn.
                    var userOpt = userRepository.findById(userId);
                    if (userOpt.isEmpty()) {
                        writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                                "Phiên đăng nhập không còn hợp lệ — vui lòng đăng nhập lại.");
                        return;
                    }
                    String status = userOpt.get().getStatus();
                    if ("INACTIVE".equalsIgnoreCase(status) || "LOCKED".equalsIgnoreCase(status)) {
                        writeError(response, HttpServletResponse.SC_FORBIDDEN,
                                "Tài khoản đã bị vô hiệu hóa hoặc tạm khóa — vui lòng liên hệ HR.");
                        return;
                    }
                    var principal = new AuthPrincipal(userId, employeeCode, role);
                    var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + (role == null ? "EMPLOYEE" : role)));
                    var authentication = new UsernamePasswordAuthenticationToken(principal, null, authorities);
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    /** Khi buộc đổi mật khẩu, chỉ cho thao tác tài khoản tối thiểu (không vào API nghiệp vụ). */
    private boolean forceChangeAllowed(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
        String uri = request.getRequestURI();
        return uri != null && (uri.contains("/auth/") || uri.contains("/actuator/health"));
    }

    /** Trả lỗi JSON ngắn gọn cho client (giống shape ApiResponse). */
    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"success\":false,\"message\":\"" + message + "\"}");
    }

    /** Thông tin người dùng đang đăng nhập, lấy từ token. */
    public record AuthPrincipal(UUID userId, String employeeCode, String role) {
    }
}
