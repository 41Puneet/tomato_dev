package com.tomato_dev.entities.auth.service;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import org.springframework.beans.factory.annotation.Value;
import com.tomato_dev.entities.auth.User;
import com.tomato_dev.entities.auth.dto.AuthResponse;
import com.tomato_dev.entities.auth.dto.LoginRequest;
import com.tomato_dev.entities.auth.dto.RegisterRequest;
import com.tomato_dev.entities.auth.repository.UserRepository;
import com.tomato_dev.entities.auth.security.JwtService;
import com.tomato_dev.entities.common.enums.Role;

@Service
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private AuthenticationManager authenticationManager;
    private JwtService jwtService;

    @Value("${app.security.jwt-expiration:3600000}")
    private long jwtExpiration;
    
    public AuthService(
        UserRepository userRepository,
        PasswordEncoder passwordEncoder,
        AuthenticationManager authenticationManager,
        JwtService jwtService
    ){
        this.userRepository=userRepository;
        this.passwordEncoder=passwordEncoder;
        this.authenticationManager=authenticationManager;
        this.jwtService=jwtService;
    }
    public AuthResponse register(RegisterRequest request){
        String email=request.email().trim().toLowerCase();
        if(userRepository.existsByEmail(email)){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Email is already registered");
        }
        if(userRepository.existsByPhoneNumber(request.phoneNumber())){
            throw new ResponseStatusException(HttpStatus.CONFLICT,"User not found with this Phone number");
        }
        User user=new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPhoneNumber(request.phoneNumber());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(Role.CUSTOMER);
        user.setEnabled(true);
        User savedUser=userRepository.save(user);
        String token=jwtService.generateToken(savedUser);

      return buildResponse(savedUser,token);
    }

    public AuthResponse login(LoginRequest request){
        String email=request.email().trim().toLowerCase();
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.password()));
        User user=userRepository.findByEmail(email).orElseThrow(()-> new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password"));
        String token=jwtService.generateToken(user);
        return buildResponse(user,token);
    }
    private AuthResponse buildResponse(User user,String token){
        return new AuthResponse(
            user.getId(),
            user.getFullName(),
            user.getEmail(),
            user.getRole().name(),
            "Bearer",
            token,
            jwtExpiration/1000
        );
    }
}
