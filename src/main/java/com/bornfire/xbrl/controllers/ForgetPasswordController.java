package com.bornfire.xbrl.controllers;

import java.security.NoSuchAlgorithmException;
import java.security.spec.InvalidKeySpecException;
import java.util.Calendar;
import java.util.Date;
import java.util.Optional;
import java.util.Random;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.bornfire.xbrl.config.PasswordEncryption;
import com.bornfire.xbrl.entities.UserProfile;
import com.bornfire.xbrl.entities.UserProfileRep;
import com.bornfire.xbrl.services.AuditService;
import com.bornfire.xbrl.services.LoginServices;

/*
 * WHAT: This class runs the Forget Password screens.
 * WHY: A user who forgot the password can set a new one after an OTP check.
 * HOW: Step 1 find the account, step 2 show user id and user name,
 *      step 3 send OTP, step 4 check OTP, step 5 save the new password
 *      in BRF_USER_PROFILE_TABLE.
 */
@Controller
public class ForgetPasswordController {

	/*
	 * WHAT: Names of values kept in the browser session.
	 * WHY: The user is not logged in, so the session remembers which account and which OTP we are working on.
	 * HOW: Each name is a plain text key. We read and write it with session.getAttribute and session.setAttribute.
	 */
	private static final String STEP = "FP_STEP";
	private static final String USER_ID = "FP_USER_ID";
	private static final String USER_NAME = "FP_USER_NAME";
	private static final String OTP = "FP_OTP";
	private static final String OTP_TIME = "FP_OTP_TIME";
	private static final String OTP_TRY = "FP_OTP_TRY";
	private static final String OTP_OK = "FP_OTP_OK";

	/* WHAT: How many wrong OTP tries are allowed. WHY: Stops guessing. HOW: Count goes up by 1 on each wrong OTP. */
	private static final int OTP_MAX_TRY = 3;

	/* WHAT: How long the OTP stays valid. WHY: An old OTP should not work later. HOW: 5 minutes in milliseconds. */
	private static final long OTP_LIFE_MS = 5 * 60 * 1000;

	@Autowired
	private UserProfileRep userProfileRep;

	@Autowired
	private LoginServices loginServices;

	@Autowired
	private AuditService auditService;

	/*
	 * WHAT: Opens the Forget Password page.
	 * WHY: The button under Log in comes here.
	 * HOW: If the address has start=yes, old reset data is cleared and we begin at the User Id box.
	 */
	@GetMapping("/forget-password")
	public String openPage(HttpServletRequest request, @RequestParam(value = "start", required = false) String start,
			@RequestParam(value = "userid", required = false) String typedId, Model model) {
		HttpSession session = request.getSession(true);
		if (start != null && start.equals("yes")) {
			clearResetData(session);
			fillPage(session, model, "find", null);
			return "XBRLForgetPassword";
		}

		/*
		 * WHAT: User Id carried from the login page.
		 * WHY: If the user already typed the id, we can show that account at once.
		 * HOW: The login button adds ?userid= to this address. Then we read the table.
		 */
		if (typedId != null && typedId.trim().length() > 0) {
			return showAccount(session, model, typedId);
		}

		String step = (String) session.getAttribute(STEP);
		if (step == null || step.trim().length() == 0) {
			step = "find";
			session.setAttribute(STEP, step);
		}
		fillPage(session, model, step, null);
		return "XBRLForgetPassword";
	}

	/*
	 * WHAT: Looks up the account from the User Id typed on the page.
	 * WHY: We must show the real user id and user name before sending an OTP.
	 * HOW: Read BRF_USER_PROFILE_TABLE by user id. If that fails, try the user name column.
	 */
	@PostMapping("/forget-password/find")
	public String findAccount(HttpServletRequest request, @RequestParam("userid") String typedId, Model model) {
		HttpSession session = request.getSession(true);
		clearResetData(session);
		return showAccount(session, model, typedId);
	}

	/*
	 * WHAT: Shows the user id and user name after the account is found.
	 * WHY: The user must see the account before the OTP is sent.
	 * HOW: Read one row, keep the id and name in the session, then open step 2.
	 */
	private String showAccount(HttpSession session, Model model, String typedId) {
		clearResetData(session);
		String userId = "";
		if (typedId != null) {
			userId = typedId.trim().toUpperCase();
		}
		if (userId.length() == 0) {
			fillPage(session, model, "find", "Please enter the User Id.");
			return "XBRLForgetPassword";
		}

		UserProfile user = findUser(userId);
		if (user == null) {
			fillPage(session, model, "find", "User Id not found. Please check and try again.");
			return "XBRLForgetPassword";
		}

		String blockMessage = accountBlockReason(user);
		session.setAttribute(USER_ID, user.getUserid());
		session.setAttribute(USER_NAME, user.getUsername());
		session.setAttribute(STEP, "account");
		if (blockMessage != null) {
			fillPage(session, model, "account", blockMessage);
			model.addAttribute("blocked", "yes");
			return "XBRLForgetPassword";
		}
		if (!hasContact(user)) {
			fillPage(session, model, "account",
					"This account has no mobile number or email. Please contact the administrator.");
			model.addAttribute("blocked", "yes");
			return "XBRLForgetPassword";
		}

		fillPage(session, model, "account", null);
		return "XBRLForgetPassword";
	}

	/*
	 * WHAT: Creates a 6 digit OTP and sends it.
	 * WHY: Only the person who has the saved mobile or email should reset the password.
	 * HOW: Build the OTP with a simple loop, keep it in the session, then call the same SMS and email sender used at login.
	 */
	@PostMapping("/forget-password/send-otp")
	public String sendOtp(HttpServletRequest request, Model model) {
		HttpSession session = request.getSession(true);
		String userId = (String) session.getAttribute(USER_ID);
		if (userId == null) {
			fillPage(session, model, "find", "Please find the account again.");
			return "XBRLForgetPassword";
		}

		UserProfile user = findUser(userId);
		if (user == null) {
			clearResetData(session);
			fillPage(session, model, "find", "User Id not found. Please check and try again.");
			return "XBRLForgetPassword";
		}
		String blockMessage = accountBlockReason(user);
		if (blockMessage != null || !hasContact(user)) {
			session.setAttribute(STEP, "account");
			fillPage(session, model, "account",
					blockMessage != null ? blockMessage : "OTP cannot be sent for this account.");
			model.addAttribute("blocked", "yes");
			return "XBRLForgetPassword";
		}

		String otp = makeOtp();
		String sendResult = loginServices.sendclientotp(otp, user.getRole_id(), user);

		/*
		 * WHAT: A server-side copy of the OTP.
		 * WHY: Login already prints its OTP on the server, so the same check is possible here.
		 * HOW: The value is not written on the web page. The user still has to type it.
		 */
		System.out.println("Forget password OTP for " + user.getUserid() + " : " + otp);

		session.setAttribute(OTP, otp);
		session.setAttribute(OTP_TIME, Long.valueOf(System.currentTimeMillis()));
		session.setAttribute(OTP_TRY, Integer.valueOf(0));
		session.setAttribute(OTP_OK, "N");
		session.setAttribute(STEP, "otp");
		fillPage(session, model, "otp", null);
		if (sendResult != null && sendResult.equals("Otpsendsuccessfully")) {
			model.addAttribute("info",
					"OTP sent to the mobile number and email saved on this account. It is valid for 5 minutes.");
		} else {
			model.addAttribute("error",
					"OTP could not be delivered to the mobile number or email. Please contact the administrator.");
		}
		return "XBRLForgetPassword";
	}

	/*
	 * WHAT: Checks the OTP typed by the user.
	 * WHY: The new password screen must open only after the correct OTP.
	 * HOW: Compare the typed value with the OTP kept in the session. Allow 3 tries.
	 */
	@PostMapping("/forget-password/verify-otp")
	public String verifyOtp(HttpServletRequest request, @RequestParam("otp") String typedOtp, Model model) {
		HttpSession session = request.getSession(true);
		String savedOtp = (String) session.getAttribute(OTP);
		String userId = (String) session.getAttribute(USER_ID);
		if (userId == null || savedOtp == null) {
			fillPage(session, model, "find", "Please find the account and send the OTP again.");
			return "XBRLForgetPassword";
		}

		if (isOtpExpired(session)) {
			session.removeAttribute(OTP);
			session.setAttribute(OTP_OK, "N");
			session.setAttribute(STEP, "account");
			fillPage(session, model, "account", "OTP expired. Please send a new OTP.");
			return "XBRLForgetPassword";
		}

		String otpText = "";
		if (typedOtp != null) {
			otpText = typedOtp.trim();
		}

		if (otpText.equals(savedOtp)) {
			session.removeAttribute(OTP);
			session.setAttribute(OTP_OK, "Y");
			session.setAttribute(STEP, "password");
			fillPage(session, model, "password", null);
			return "XBRLForgetPassword";
		}

		int tries = 0;
		Object tryValue = session.getAttribute(OTP_TRY);
		if (tryValue != null) {
			tries = ((Integer) tryValue).intValue();
		}
		tries = tries + 1;
		session.setAttribute(OTP_TRY, Integer.valueOf(tries));

		if (tries >= OTP_MAX_TRY) {
			session.removeAttribute(OTP);
			session.setAttribute(OTP_OK, "N");
			session.setAttribute(STEP, "account");
			fillPage(session, model, "account", "Wrong OTP 3 times. Please send a new OTP.");
			return "XBRLForgetPassword";
		}

		session.setAttribute(STEP, "otp");
		int left = OTP_MAX_TRY - tries;
		fillPage(session, model, "otp", "Wrong OTP. Tries left: " + left);
		return "XBRLForgetPassword";
	}

	/*
	 * WHAT: Saves the new password in BRF_USER_PROFILE_TABLE.
	 * WHY: This is the last step of the reset.
	 * HOW: Check that OTP was already correct, both password boxes match, the password is strong,
	 *      then store it with the same encryption used at login.
	 */
	@PostMapping("/forget-password/update")
	public String updatePassword(HttpServletRequest request, @RequestParam("newPassword") String newPassword,
			@RequestParam("confirmPassword") String confirmPassword, Model model) {
		HttpSession session = request.getSession(true);
		String userId = (String) session.getAttribute(USER_ID);
		String otpOk = (String) session.getAttribute(OTP_OK);
		if (userId == null || otpOk == null || !otpOk.equals("Y")) {
			clearResetData(session);
			fillPage(session, model, "find", "Please complete OTP verification before setting a new password.");
			return "XBRLForgetPassword";
		}

		if (newPassword == null || confirmPassword == null || newPassword.trim().length() == 0
				|| confirmPassword.trim().length() == 0) {
			session.setAttribute(STEP, "password");
			fillPage(session, model, "password", "Please enter the new password and confirm password.");
			return "XBRLForgetPassword";
		}

		if (!newPassword.equals(confirmPassword)) {
			session.setAttribute(STEP, "password");
			fillPage(session, model, "password", "New password and confirm password are not the same.");
			return "XBRLForgetPassword";
		}

		if (!isStrongPassword(newPassword)) {
			session.setAttribute(STEP, "password");
			fillPage(session, model, "password",
					"Password must be at least 14 characters and include an uppercase letter, a lowercase letter, a number, and one of @ $ ! % * ? &.");
			return "XBRLForgetPassword";
		}

		UserProfile user = findUser(userId);
		if (user == null) {
			clearResetData(session);
			fillPage(session, model, "find", "User Id not found. Please start again.");
			return "XBRLForgetPassword";
		}

		try {
			/*
			 * WHAT: Stop reuse of the current password.
			 * WHY: A reset should give a different password.
			 * HOW: PasswordEncryption.validatePassword compares the typed password with the saved hash.
			 */
			if (user.getPassword() != null && PasswordEncryption.validatePassword(newPassword, user.getPassword())) {
				session.setAttribute(STEP, "password");
				fillPage(session, model, "password", "New password must be different from the old password.");
				return "XBRLForgetPassword";
			}

			/*
			 * WHAT: The value written into the password column.
			 * WHY: Login does not store the plain password. It stores a hash.
			 * HOW: getEncryptedPassword makes the same hash that login checks later.
			 */
			String encryptedPassword = PasswordEncryption.getEncryptedPassword(newPassword);
			user.setPassword(encryptedPassword);
			user.setLogin_flg("Y");
			user.setNo_of_attmp(0);
			user.setUser_locked_flg("N");
			if (user.getLogin_status() == null || user.getLogin_status().equalsIgnoreCase("Inactive")) {
				user.setLogin_status("Active");
			}
			if (user.getLog_in_count() == null || user.getLog_in_count().equals("0")) {
				user.setLog_in_count("1");
			}

			int expiryDays = 90;
			if (user.getPass_exp_days() != null && user.getPass_exp_days().trim().length() > 0) {
				expiryDays = Integer.parseInt(user.getPass_exp_days().trim());
			}
			Calendar calendar = Calendar.getInstance();
			calendar.add(Calendar.DATE, expiryDays);
			user.setPass_exp_date(calendar.getTime());
			user.setModify_user(user.getUserid());
			user.setModify_time(new Date());

			userProfileRep.save(user);
			auditService.createBusinessAudit(user.getUserid(), "Password Reset", "Forget Password", null,
					"BRF_USER_PROFILE_TABLE");

			clearResetData(session);
			session.setAttribute(STEP, "done");
			fillPage(session, model, "done", null);
			model.addAttribute("info", "Password updated. Please log in with the new password.");
			return "XBRLForgetPassword";
		} catch (NoSuchAlgorithmException ex) {
			session.setAttribute(STEP, "password");
			fillPage(session, model, "password", "Unable to update the password. Please contact the administrator.");
			return "XBRLForgetPassword";
		} catch (InvalidKeySpecException ex) {
			session.setAttribute(STEP, "password");
			fillPage(session, model, "password", "Unable to update the password. Please contact the administrator.");
			return "XBRLForgetPassword";
		} catch (NumberFormatException ex) {
			session.setAttribute(STEP, "password");
			fillPage(session, model, "password", "Password expiry days on this account are not valid. Please contact the administrator.");
			return "XBRLForgetPassword";
		}
	}

	/*
	 * WHAT: Puts the values the HTML page needs onto the model.
	 * WHY: The page shows a different box for each step.
	 * HOW: step decides which form is visible. userId and userName come from the session.
	 */
	private void fillPage(HttpSession session, Model model, String step, String error) {
		session.setAttribute(STEP, step);
		model.addAttribute("step", step);
		model.addAttribute("userId", session.getAttribute(USER_ID));
		model.addAttribute("userName", session.getAttribute(USER_NAME));
		if (error != null) {
			model.addAttribute("error", error);
		}
	}

	/*
	 * WHAT: Removes the reset values from the session.
	 * WHY: A finished or restarted reset must not reuse an old OTP.
	 * HOW: removeAttribute deletes one key at a time.
	 */
	private void clearResetData(HttpSession session) {
		session.removeAttribute(STEP);
		session.removeAttribute(USER_ID);
		session.removeAttribute(USER_NAME);
		session.removeAttribute(OTP);
		session.removeAttribute(OTP_TIME);
		session.removeAttribute(OTP_TRY);
		session.removeAttribute(OTP_OK);
	}

	/*
	 * WHAT: Reads one row from BRF_USER_PROFILE_TABLE.
	 * WHY: The typed value may be the user id, which is the login key.
	 * HOW: findById uses the user_id column. If nothing is found, findByusername uses the user_name column.
	 */
	private UserProfile findUser(String typedValue) {
		if (typedValue == null || typedValue.trim().length() == 0) {
			return null;
		}
		String value = typedValue.trim().toUpperCase();
		Optional<UserProfile> byId = userProfileRep.findById(value);
		if (byId.isPresent()) {
			return byId.get();
		}
		Optional<UserProfile> byName = userProfileRep.findByusername(value);
		if (byName.isPresent()) {
			return byName.get();
		}
		Optional<UserProfile> byNameAsTyped = userProfileRep.findByusername(typedValue.trim());
		if (byNameAsTyped.isPresent()) {
			return byNameAsTyped.get();
		}
		return null;
	}

	/*
	 * WHAT: A reason to stop the reset, or null if the account can continue.
	 * WHY: A disabled or inactive account should not get a new password from this screen.
	 * HOW: Read the same flags the login check uses. A lock caused only by wrong passwords is not blocked here.
	 */
	private String accountBlockReason(UserProfile user) {
		if (!user.hasRtAccess()) {
			return "This account does not have access to RiskInsights. Please contact the administrator.";
		}
		if (user.getDisable_flg() != null && user.getDisable_flg().equals("Y")) {
			return "This account is disabled. Please contact the administrator.";
		}
		if (user.getEntity_flg() != null && user.getEntity_flg().equals("N")) {
			return "This account is not active. Please contact the administrator.";
		}
		if (user.getUser_status() != null && user.getUser_status().equalsIgnoreCase("Inactive")) {
			return "This account is inactive. Please contact the administrator.";
		}
		return null;
	}

	/*
	 * WHAT: Checks that the account can receive an OTP.
	 * WHY: The OTP is sent to the mobile number and email already saved on the row.
	 * HOW: Either a mobile number or an email is enough.
	 */
	private boolean hasContact(UserProfile user) {
		boolean hasMobile = user.getMob_number() != null && user.getMob_number().trim().length() > 0;
		boolean hasEmail = user.getEmail_id() != null && user.getEmail_id().trim().length() > 0;
		return hasMobile || hasEmail;
	}

	/*
	 * WHAT: Makes a 6 digit OTP.
	 * WHY: The user must type this code to prove they received it.
	 * HOW: Take 6 random digits from 0 to 9 and join them into one string.
	 */
	private String makeOtp() {
		String otp = "";
		Random random = new Random();
		int i = 0;
		while (i < 6) {
			int digit = random.nextInt(10);
			otp = otp + digit;
			i = i + 1;
		}
		return otp;
	}

	/*
	 * WHAT: Says if the OTP is older than 5 minutes.
	 * WHY: A late OTP should not open the password screen.
	 * HOW: Subtract the send time from the current time and compare with OTP_LIFE_MS.
	 */
	private boolean isOtpExpired(HttpSession session) {
		Object timeValue = session.getAttribute(OTP_TIME);
		if (timeValue == null) {
			return true;
		}
		long sentTime = ((Long) timeValue).longValue();
		long now = System.currentTimeMillis();
		if (now - sentTime > OTP_LIFE_MS) {
			return true;
		}
		return false;
	}

	/*
	 * WHAT: Checks the new password rules.
	 * WHY: This is the same strength rule already used when a logged-in user changes the password.
	 * HOW: Walk through each character and mark upper, lower, number, and special character.
	 */
	private boolean isStrongPassword(String password) {
		if (password == null || password.length() < 14) {
			return false;
		}
		boolean hasUpper = false;
		boolean hasLower = false;
		boolean hasNumber = false;
		boolean hasSpecial = false;
		int i = 0;
		while (i < password.length()) {
			char ch = password.charAt(i);
			if (ch >= 'A' && ch <= 'Z') {
				hasUpper = true;
			} else if (ch >= 'a' && ch <= 'z') {
				hasLower = true;
			} else if (ch >= '0' && ch <= '9') {
				hasNumber = true;
			} else if (ch == '@' || ch == '$' || ch == '!' || ch == '%' || ch == '*' || ch == '?' || ch == '&') {
				hasSpecial = true;
			}
			i = i + 1;
		}
		if (hasUpper && hasLower && hasNumber && hasSpecial) {
			return true;
		}
		return false;
	}
}
