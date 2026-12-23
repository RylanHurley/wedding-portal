package com.rylanhurley.weddingportal.web;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.rylanhurley.weddingportal.person.AccountService;
import com.rylanhurley.weddingportal.person.EmailCodes;
import com.rylanhurley.weddingportal.person.EmailSender;
import com.rylanhurley.weddingportal.person.Limits;
import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.person.SignIns;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.MemberService.JoinResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.propertyeditors.StringTrimmerEditor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Getting in: type the planner's code, make an account with Google or an email, and stay signed in.
 * The session only remembers where someone is in these steps. {@link SignIns} remembers who they are.
 */
@Controller
class AccountController {

	private static final String WEDDING_CODE = "weddingCode";
	private static final String EMAIL_CODE = "emailCode";

	/** The email step someone is on. The name is only asked for when they make an account. */
	record EmailStep(UUID id, String email, String name) implements java.io.Serializable {
	}

	private final MemberService members;
	private final AccountService accounts;
	private final EmailCodes codes;
	private final EmailSender email;
	private final SignIns signIns;
	private final Limits limits;

	AccountController(MemberService members, AccountService accounts, EmailCodes codes, EmailSender email,
			SignIns signIns, Limits limits) {
		this.members = members;
		this.accounts = accounts;
		this.codes = codes;
		this.email = email;
		this.signIns = signIns;
		this.limits = limits;
	}

	/** Phones like to add a space after an email they fill in. */
	@InitBinder
	void ignoreSpacesAround(WebDataBinder binder) {
		binder.registerCustomEditor(String.class, new StringTrimmerEditor(false));
	}

	@GetMapping("/login")
	String login(@AuthenticationPrincipal PortalUser user, Model model) {
		model.addAttribute("emailReady", email.isReady());
		return user == null ? "login" : "redirect:/home";
	}

	@GetMapping("/join")
	String joinForm(@AuthenticationPrincipal PortalUser user, Model model) {
		model.addAttribute("signedIn", user != null);
		return user != null && user.isAdmin() ? "redirect:/planner" : "client/join";
	}

	@PostMapping("/join")
	String join(@AuthenticationPrincipal PortalUser user, @RequestParam @Size(max = 100) String code,
			HttpServletRequest request, RedirectAttributes flash) {
		boolean allowed = user != null ? limits.allow("wedding code", "person " + user.personId(), 10, Duration.ofHours(1))
				: limits.allow("wedding code", "address " + request.getRemoteAddr(), 60, Duration.ofHours(1));
		JoinResult result = !allowed ? JoinResult.LOCKED
				: user != null && !user.isAdmin() ? members.join(user.personId(), code) : members.check(code);
		if (result != JoinResult.JOINED) {
			flash.addFlashAttribute("problem", result);
			return "redirect:/join";
		}
		if (user != null) {
			return "redirect:/home";
		}
		request.getSession().setAttribute(WEDDING_CODE, code);
		return "redirect:/join/account";
	}

	@GetMapping("/join/account")
	String accountForm(@AuthenticationPrincipal PortalUser user, HttpSession session, Model model) {
		Optional<String> wedding = Optional.ofNullable((String) session.getAttribute(WEDDING_CODE))
				.flatMap(members::weddingName);
		if (user != null || wedding.isEmpty()) {
			return "redirect:/join";
		}
		model.addAttribute("wedding", wedding.get());
		model.addAttribute("emailReady", email.isReady());
		return "client/account";
	}

	@PostMapping("/login/email")
	String sendCode(@RequestParam("email") @NotBlank @Email @Size(max = 254) String address,
			@RequestParam(required = false) @Size(max = 120) String name,
			@RequestParam(defaultValue = "false") boolean joining, HttpServletRequest request,
			RedirectAttributes flash) {
		if (accounts.isPlanner(address)) {
			return "redirect:/oauth2/authorization/google";
		}
		HttpSession session = request.getSession();
		String weddingCode = (String) session.getAttribute(WEDDING_CODE);
		JoinResult wedding = weddingCode == null ? null : members.check(weddingCode);
		if (joining && wedding != JoinResult.JOINED) {
			// We no longer know their wedding, and a new person without one gets no email. Say so instead of leaving them waiting.
			flash.addFlashAttribute(wedding == null ? "startOver" : "problem", wedding == null ? true : wedding);
			return "redirect:/join";
		}
		Optional<UUID> sent = limits.allow("ask for code", request.getRemoteAddr(), 60, Duration.ofHours(1))
				? codes.send(address, name, wedding == JoinResult.JOINED) : Optional.empty();
		if (sent.isEmpty()) {
			flash.addFlashAttribute("tooMany", true);
			return joining ? "redirect:/join/account" : "redirect:/login";
		}
		session.setAttribute(EMAIL_CODE, new EmailStep(sent.get(), address, name));
		return "redirect:/login/code";
	}

	@GetMapping("/login/code")
	String codeForm(@AuthenticationPrincipal PortalUser user, HttpSession session, Model model) {
		EmailStep step = (EmailStep) session.getAttribute(EMAIL_CODE);
		if (user != null || step == null) {
			return "redirect:/login";
		}
		model.addAttribute("step", step);
		model.addAttribute("joining", session.getAttribute(WEDDING_CODE) != null);
		return "login-code";
	}

	@PostMapping("/login/code")
	String checkCode(@RequestParam @Size(max = 100) String code, HttpServletRequest request,
			HttpServletResponse response, RedirectAttributes flash) {
		HttpSession session = request.getSession();
		EmailStep step = (EmailStep) session.getAttribute(EMAIL_CODE);
		if (step == null) {
			return "redirect:/login";
		}
		Optional<PortalUser> user = codes.signIn(step.id(), code);
		if (user.isEmpty()) {
			flash.addFlashAttribute("problem", codes.stillWorks(step.id()) ? "WRONG" : "OVER");
			return "redirect:/login/code";
		}
		session.removeAttribute(EMAIL_CODE);
		signIns.start(user.get().personId(), null, request, response);
		return "redirect:/home";
	}

	/** Where everyone lands after signing in. Someone who typed a wedding code first joins it here. */
	@GetMapping("/home")
	String home(@AuthenticationPrincipal PortalUser user, HttpSession session, RedirectAttributes flash) {
		String weddingCode = (String) session.getAttribute(WEDDING_CODE);
		session.removeAttribute(WEDDING_CODE);
		if (user.isAdmin()) {
			return "redirect:/planner";
		}
		if (weddingCode != null) {
			JoinResult result = members.join(user.personId(), weddingCode);
			if (result != JoinResult.JOINED) {
				flash.addFlashAttribute("problem", result);
				return "redirect:/join";
			}
		}
		return "redirect:/weddings";
	}

	@PostMapping("/sign-out-everywhere")
	String signOutEverywhere(@AuthenticationPrincipal PortalUser user) {
		signIns.endEverywhere(user.personId());
		return "redirect:/login";
	}
}
