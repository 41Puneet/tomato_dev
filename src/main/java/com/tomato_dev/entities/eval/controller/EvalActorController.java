package com.tomato_dev.entities.eval.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato_dev.entities.eval.dto.EvalActorsRequest;
import com.tomato_dev.entities.eval.dto.EvalActorsResponse;
import com.tomato_dev.entities.eval.service.EvalActorService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/eval")
public class EvalActorController {
    private final EvalActorService evalActorService;

    public EvalActorController(EvalActorService evalActorService) {
        this.evalActorService = evalActorService;
    }

    @PostMapping("/actors")
    public ResponseEntity<EvalActorsResponse> create(@Valid @RequestBody EvalActorsRequest request) {
        return ResponseEntity.ok(evalActorService.create(request));
    }
}
