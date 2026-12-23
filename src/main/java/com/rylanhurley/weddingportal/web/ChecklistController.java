package com.rylanhurley.weddingportal.web;

import java.util.UUID;

import com.rylanhurley.weddingportal.task.ChecklistItem.Unit;
import com.rylanhurley.weddingportal.task.ChecklistService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** The steps every new wedding starts with. */
@Controller
@RequestMapping("/planner/checklist")
class ChecklistController {

	private static final String CHECKLIST = "redirect:/planner/checklist";

	private final ChecklistService checklist;

	ChecklistController(ChecklistService checklist) {
		this.checklist = checklist;
	}

	@GetMapping
	String checklist(Model model) {
		model.addAttribute("items", checklist.items());
		model.addAttribute("units", Unit.values());
		return "planner/checklist";
	}

	@PostMapping
	String add(@RequestParam @NotBlank @Size(max = 200) String title,
			@RequestParam(required = false) @Min(1) @Max(999) Integer amount,
			@RequestParam(defaultValue = "MONTHS") Unit unit, @RequestParam(defaultValue = "false") boolean forCouple) {
		checklist.add(title, amount, unit, forCouple);
		return CHECKLIST;
	}

	@PostMapping("/{itemId}")
	String change(@PathVariable UUID itemId, @RequestParam @NotBlank @Size(max = 200) String title,
			@RequestParam(required = false) @Min(1) @Max(999) Integer amount,
			@RequestParam(defaultValue = "MONTHS") Unit unit, @RequestParam(defaultValue = "false") boolean forCouple) {
		checklist.change(itemId, title, amount, unit, forCouple);
		return CHECKLIST;
	}

	@PostMapping("/{itemId}/delete")
	String delete(@PathVariable UUID itemId) {
		checklist.delete(itemId);
		return CHECKLIST;
	}
}
