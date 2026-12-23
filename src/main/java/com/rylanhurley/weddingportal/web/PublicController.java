package com.rylanhurley.weddingportal.web;

import com.rylanhurley.weddingportal.person.PortalUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class PublicController {

	@GetMapping("/")
	String site() {
		return "site";
	}

	@GetMapping("/login")
	String login(@AuthenticationPrincipal PortalUser user) {
		return user == null ? "login" : "redirect:/home";
	}

	/** Where everyone lands after signing in. */
	@GetMapping("/home")
	String home(@AuthenticationPrincipal PortalUser user) {
		return user.isAdmin() ? "redirect:/planner" : "redirect:/weddings";
	}
}
