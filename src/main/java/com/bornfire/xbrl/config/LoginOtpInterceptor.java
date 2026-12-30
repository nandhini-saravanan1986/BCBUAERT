package com.bornfire.xbrl.config;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Blocks every controller request of a logged-in user until the login OTP is verified, so that no page can be opened
 * by its URL after the password step only. Static files are not affected.
 */
public class LoginOtpInterceptor implements HandlerInterceptor {

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws Exception {
		HttpSession session = request.getSession(false);
		if (!(handler instanceof HandlerMethod) || session == null || session.getAttribute("USERID") == null
				|| Boolean.TRUE.equals(session.getAttribute("LOGIN_OTP_VERIFIED"))) {
			return true;
		}
		if ("XMLHttpRequest".equals(request.getHeader("X-Requested-With"))) {
			response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "OTP verification is pending.");
			return false;
		}
		response.sendRedirect(
				request.getContextPath() + (mustChangePassword(session) ? "/change-password" : "/login-otp"));
		return false;
	}

	/** First login or expired password: the password is changed before the application opens, without a login OTP. */
	public static boolean mustChangePassword(HttpSession session) {
		return Boolean.TRUE.equals(session.getAttribute("FORCE_PASSWORD_CHANGE"))
				|| Boolean.TRUE.equals(session.getAttribute("PASSWORD_EXPIRED"));
	}
}
