package dev.uptime.monitor.target;

import java.net.URI;
import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/targets")
public class TargetController {

	private final TargetService service;

	public TargetController(TargetService service) {
		this.service = service;
	}

	@GetMapping
	public List<TargetResponse> list() {
		return service.findAll();
	}

	@GetMapping("/{id}")
	public TargetResponse get(@PathVariable Long id) {
		return service.findById(id);
	}

	@PostMapping
	public ResponseEntity<TargetResponse> create(@Valid @RequestBody TargetRequest request) {
		TargetResponse created = service.create(request);
		return ResponseEntity.created(URI.create("/api/targets/" + created.id())).body(created);
	}

	@PutMapping("/{id}")
	public TargetResponse update(@PathVariable Long id, @Valid @RequestBody TargetRequest request) {
		return service.update(id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id) {
		service.delete(id);
	}

}
