package com.example.appsaudebackend.paciente.service;

import com.example.appsaudebackend.modules.auth.model.UsuarioAuth;
import com.example.appsaudebackend.modules.auth.repository.UsuarioAuthRepository;
import com.example.appsaudebackend.modules.auth.service.AuthAccountService;
import com.example.appsaudebackend.modules.paciente.dto.request.AlterarSenhaRequestDto;
import com.example.appsaudebackend.modules.paciente.dto.request.AtualizarPerfilRequestDto;
import com.example.appsaudebackend.modules.paciente.persistencia.PacienteModel;
import com.example.appsaudebackend.modules.paciente.persistencia.PacienteRepository;
import com.example.appsaudebackend.modules.paciente.service.PacientePerfilService;
import com.example.appsaudebackend.shared.exception.ConflitoException;
import com.example.appsaudebackend.shared.exception.RegraNegocioException;
import com.example.appsaudebackend.shared.exception.RecursoNaoEncontradoException;
import com.example.appsaudebackend.modules.perfil.service.FotoPerfilService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PacientePerfilServiceTest {
    @Mock PacienteRepository pacienteRepository;
    @Mock UsuarioAuthRepository authRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock FotoPerfilService fotoService;
    @Mock AuthAccountService accountService;
    @InjectMocks PacientePerfilService service;

    private PacienteModel paciente() {
        UsuarioAuth auth = new UsuarioAuth();
        auth.setId(10L);
        auth.setEmail("ana@example.com");
        auth.setSenha("hash-antiga");
        PacienteModel paciente = new PacienteModel();
        paciente.setId(1L);
        paciente.setNome("Ana");
        paciente.setEmail("ana@example.com");
        paciente.setTelefone("111");
        paciente.setUsuarioAuth(auth);
        return paciente;
    }

    @Test
    void obterRetornaPerfilAssociadoAoEmailAutenticado() {
        when(pacienteRepository.findByUsuarioAuthEmailIgnoreCase("ana@example.com"))
                .thenReturn(Optional.of(paciente()));

        var perfil = service.obter("ana@example.com");

        assertAll(
                () -> assertEquals("Ana", perfil.nome()),
                () -> assertEquals("ana@example.com", perfil.email()),
                () -> assertEquals("111", perfil.telefone())
        );
    }

    @Test
    void atualizarNormalizaEmailEAtualizaContaEPerfil() {
        PacienteModel paciente = paciente();
        when(pacienteRepository.findByUsuarioAuthEmailIgnoreCase("ana@example.com"))
                .thenReturn(Optional.of(paciente));
        when(accountService.normalizar(" ANA+novo@Example.com ")).thenReturn("ana+novo@example.com");
        when(pacienteRepository.save(paciente)).thenReturn(paciente);

        var resposta = service.atualizar("ana@example.com",
                new AtualizarPerfilRequestDto("Ana Silva", " ANA+novo@Example.com ", "222"));

        assertAll(
                () -> assertEquals("Ana Silva", resposta.nome()),
                () -> assertEquals("ana+novo@example.com", resposta.email()),
                () -> assertEquals("222", resposta.telefone()),
                () -> assertEquals("ana+novo@example.com", paciente.getUsuarioAuth().getEmail())
        );
        verify(accountService).garantirEmailDisponivel("ana+novo@example.com", 10L);
        verify(authRepository).save(paciente.getUsuarioAuth());
        verify(pacienteRepository).save(paciente);
    }

    @Test
    void emailEmUsoImpedeAtualizacaoSemPersistir() {
        PacienteModel paciente = paciente();
        when(pacienteRepository.findByUsuarioAuthEmailIgnoreCase("ana@example.com"))
                .thenReturn(Optional.of(paciente));
        when(accountService.normalizar("outro@example.com")).thenReturn("outro@example.com");
        doThrow(new ConflitoException("E-mail já cadastrado."))
                .when(accountService).garantirEmailDisponivel("outro@example.com", 10L);

        assertThrows(ConflitoException.class, () -> service.atualizar("ana@example.com",
                new AtualizarPerfilRequestDto("Ana", "outro@example.com", "222")));

        verify(authRepository, never()).save(any());
        verify(pacienteRepository, never()).save(any());
    }

    @Test
    void alterarSenhaVerificaAtualECodificaNovaSenha() {
        UsuarioAuth auth = paciente().getUsuarioAuth();
        when(accountService.encontrarPorEmail("ana@example.com")).thenReturn(Optional.of(auth));
        when(passwordEncoder.matches("antiga", "hash-antiga")).thenReturn(true);
        when(passwordEncoder.matches("nova", "hash-antiga")).thenReturn(false);
        when(passwordEncoder.encode("nova")).thenReturn("hash-nova");

        service.alterarSenha("ana@example.com", new AlterarSenhaRequestDto("antiga", "nova"));

        assertEquals("hash-nova", auth.getSenha());
        verify(authRepository).save(auth);
    }

    @Test
    void novaSenhaIgualASenhaAtualNaoSalva() {
        UsuarioAuth auth = paciente().getUsuarioAuth();
        when(accountService.encontrarPorEmail("ana@example.com")).thenReturn(Optional.of(auth));
        when(passwordEncoder.matches("nova", "hash-antiga")).thenReturn(true);

        assertThrows(RegraNegocioException.class, () -> service.alterarSenha("ana@example.com",
                new AlterarSenhaRequestDto("nova", "nova")));
        verify(authRepository, never()).save(any());
    }


    @Test
    void senhaAtualIncorretaNaoSalva() {
        UsuarioAuth auth = paciente().getUsuarioAuth();
        when(accountService.encontrarPorEmail("ana@example.com")).thenReturn(Optional.of(auth));
        when(passwordEncoder.matches("errada", "hash-antiga")).thenReturn(false);

        var erro = assertThrows(RegraNegocioException.class, () -> service.alterarSenha("ana@example.com",
                new AlterarSenhaRequestDto("errada", "nova")));
        assertEquals("A senha atual está incorreta.", erro.getMessage());
        verify(authRepository, never()).save(any());
    }

    @Test
    void obterFalhaQuandoPacienteNaoExiste() {
        when(pacienteRepository.findByUsuarioAuthEmailIgnoreCase("inexistente@example.com"))
                .thenReturn(Optional.empty());
        assertThrows(RecursoNaoEncontradoException.class, () -> service.obter("inexistente@example.com"));
    }
}
