package com.yahyaelomari.presales.mapping;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MappingController {

	private final MappingTable table;

	public MappingController(MappingTable table) {
		this.table = table;
	}

	@GetMapping("/api/mapping")
	public List<FindingMapping> all() {
		return this.table.rows();
	}

	@GetMapping("/api/mapping/lookup")
	public ResponseEntity<FindingMapping> lookup(@RequestParam String finding) {
		return ResponseEntity.of(this.table.lookup(finding));
	}

}
