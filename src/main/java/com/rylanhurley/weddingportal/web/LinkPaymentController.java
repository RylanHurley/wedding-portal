package com.rylanhurley.weddingportal.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.rylanhurley.weddingportal.link.LinkService;
import com.rylanhurley.weddingportal.payment.PaymentService;
import com.rylanhurley.weddingportal.wedding.Audience;
import com.rylanhurley.weddingportal.wedding.PlannerService;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/planner/weddings/{weddingId}")
class LinkPaymentController {

	private static final String LINKS = "redirect:/planner/weddings/{weddingId}#links";
	private static final String PAYMENTS = "redirect:/planner/weddings/{weddingId}#payments";

	private final PlannerService planner;
	private final LinkService links;
	private final PaymentService payments;

	LinkPaymentController(PlannerService planner, LinkService links, PaymentService payments) {
		this.planner = planner;
		this.links = links;
		this.payments = payments;
	}

	@PostMapping("/links")
	String addLink(@PathVariable UUID weddingId, @RequestParam @NotBlank @Size(max = 200) String title,
			@RequestParam @Size(max = 2000) String url, @RequestParam Audience audience, RedirectAttributes flash) {
		planner.wedding(weddingId);
		if (!links.add(weddingId, title, url, audience)) {
			flash.addFlashAttribute("linkProblem", "That link didn't work. Copy the whole address, starting with https://");
		}
		return LINKS;
	}

	@PostMapping("/links/{linkId}/delete")
	String deleteLink(@PathVariable UUID weddingId, @PathVariable UUID linkId) {
		links.delete(weddingId, linkId);
		return LINKS;
	}

	@PostMapping("/payments")
	String addPayment(@PathVariable UUID weddingId, @RequestParam @NotBlank @Size(max = 200) String title,
			@RequestParam @DecimalMin("0.01") @Digits(integer = 7, fraction = 2) BigDecimal amount,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate due) {
		planner.wedding(weddingId);
		payments.add(weddingId, title, amount, due);
		return PAYMENTS;
	}

	@PostMapping("/payments/{paymentId}/received")
	String setReceived(@PathVariable UUID weddingId, @PathVariable UUID paymentId, @RequestParam boolean received) {
		payments.setReceived(weddingId, paymentId, received);
		return PAYMENTS;
	}

	@PostMapping("/payments/{paymentId}/delete")
	String deletePayment(@PathVariable UUID weddingId, @PathVariable UUID paymentId) {
		payments.delete(weddingId, paymentId);
		return PAYMENTS;
	}
}
