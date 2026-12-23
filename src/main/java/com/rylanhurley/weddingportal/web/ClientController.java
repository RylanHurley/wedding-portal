package com.rylanhurley.weddingportal.web;

import java.util.List;
import java.util.UUID;

import com.rylanhurley.weddingportal.person.PortalUser;
import com.rylanhurley.weddingportal.wedding.MemberService;
import com.rylanhurley.weddingportal.wedding.MemberService.JoinResult;
import com.rylanhurley.weddingportal.wedding.Membership;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class ClientController {

	private final MemberService members;

	ClientController(MemberService members) {
		this.members = members;
	}

	@GetMapping("/weddings")
	String weddings(@AuthenticationPrincipal PortalUser user, Model model) {
		List<Membership> all = members.memberships(user.personId());
		if (all.isEmpty()) {
			return "redirect:/join";
		}
		model.addAttribute("weddings", all.stream().filter(m -> !m.isWaiting()).map(Membership::getWedding).toList());
		model.addAttribute("waiting", all.stream().anyMatch(Membership::isWaiting));
		return "client/weddings";
	}

	@GetMapping("/weddings/{weddingId}")
	String wedding(@AuthenticationPrincipal PortalUser user, @PathVariable UUID weddingId, Model model) {
		Membership membership = members.requireMember(user.personId(), weddingId);
		model.addAttribute("wedding", membership.getWedding());
		model.addAttribute("role", membership.getRole());
		return "client/wedding";
	}

	@GetMapping("/join")
	String joinForm() {
		return "client/join";
	}

	@PostMapping("/join")
	String join(@AuthenticationPrincipal PortalUser user, @RequestParam String code, Model model) {
		JoinResult result = members.join(user.personId(), code);
		if (result == JoinResult.JOINED) {
			return "redirect:/weddings";
		}
		model.addAttribute("problem", result);
		return "client/join";
	}
}
