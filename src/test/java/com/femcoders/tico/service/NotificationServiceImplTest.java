package com.femcoders.tico.service;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.mockito.ArgumentMatchers.any;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.InjectMocks;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.junit.jupiter.params.provider.CsvSource;
import static org.mockito.Mockito.never;
import org.springframework.data.domain.Pageable;
import org.mockito.Mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import com.femcoders.tico.dto.response.NotificationResponse;
import com.femcoders.tico.entity.TicketMessage;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.exception.InvalidValueException;
import com.femcoders.tico.exception.ResourceNotFoundException;
import com.femcoders.tico.repository.TicketMessageRepository;

@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private TicketMessageRepository ticketMessageRepository;


    @Mock
    private AuthService authService;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    private User mockUser;
    private TicketMessage mockNotification;

    @BeforeEach
    void setUp() {
        mockUser = new User();
        mockUser.setId(1L);
        mockUser.setName("Ana Garcia");

        mockNotification = new TicketMessage();
        mockNotification.setId(1L);
        mockNotification.setTicketId(10L);
        mockNotification.setContent("Tu ticket ha sido actualizado");
        mockNotification.setIsRead(false);
        mockNotification.setRecipientId(1L);
        mockNotification.setAuthor(mockUser);
        mockNotification.setCreatedAt(LocalDateTime.now());

    }
    @Test
    void create_ShouldSaveNotification_WhenCalled() {
        
        notificationService.create(10L, mockUser, 2L, "Nuevo mensaje");


        verify(ticketMessageRepository, times(1)).save(any(TicketMessage.class));
    }

    @Test
    void getUnread_ShouldReturnPageOfUnreadNotifications() {

        when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        when(ticketMessageRepository.findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(mockNotification)));

        Page<NotificationResponse> result = notificationService.getUnread(0, 20);

        assertEquals(1, result.getContent().size());
        assertFalse(result.getContent().get(0).isRead());
    }

    @Test
    void getUnread_ShouldReturnEmptyPage_WhenNoUnread() {

        when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        when(ticketMessageRepository.findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        Page<NotificationResponse> result = notificationService.getUnread(0, 20);

        assertTrue(result.getContent().isEmpty());
    }

    @Test
    void getUnread_ShouldCapSizeAtMax_AndUseRequestedPage() {

        when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        when(ticketMessageRepository.findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        notificationService.getUnread(2, 1000);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(ticketMessageRepository)
                .findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), captor.capture());
        assertEquals(100, captor.getValue().getPageSize());
        assertEquals(2, captor.getValue().getPageNumber());
    }

    @ParameterizedTest
    @CsvSource({ "-1,20", "0,0", "0,-3" })
    void getUnread_ShouldThrow_WhenPageOrSizeInvalid(int page, int size) {

        assertThrows(InvalidValueException.class, () -> notificationService.getUnread(page, size));

        verify(ticketMessageRepository, never())
                .findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class));
    }

    @Test
    void markAsRead_ShouldThrowException_WhenNotificationNotFound() {

        when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        when(ticketMessageRepository.markAsReadByIdAndRecipient(99L, 1L)).thenReturn(0);


        assertThrows(ResourceNotFoundException.class, () ->
            notificationService.markAsRead(99L)
        );
    }

    @Test
    void markAsRead_ShouldSucceed_WhenNotificationExists() {

        when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        when(ticketMessageRepository.markAsReadByIdAndRecipient(1L, 1L)).thenReturn(1);


        notificationService.markAsRead(1L);


        verify(ticketMessageRepository, times(1)).markAsReadByIdAndRecipient(1L, 1L);
    }

    @Test
    void markAllAsRead_ShouldCallRepository() {

        when(authService.getAuthenticatedUser()).thenReturn(mockUser);


        notificationService.markAllAsRead();

        verify(ticketMessageRepository, times(1)).markAllAsReadByRecipient(1L);
    }

    @Test
void getAll_ShouldReturnEmptyList_WhenNoNotifications() {

    when(authService.getAuthenticatedUser()).thenReturn(mockUser);
    when(ticketMessageRepository.findByRecipientIdOrderByCreatedAtDesc(1L))
            .thenReturn(List.of());


    List<NotificationResponse> result = notificationService.getAll();


    assertTrue(result.isEmpty());
}

    private Pageable requestedPageable(int page, int size) {
        when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        when(ticketMessageRepository.findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        notificationService.getPaginatedSummary(page, size);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(ticketMessageRepository).findByRecipientIdAndIsReadFalseOrderByCreatedAtDesc(eq(1L), captor.capture());
        return captor.getValue();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5})
    void should_throw_invalid_value_when_size_is_less_than_one(int size) {
        lenient().when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        assertThrows(InvalidValueException.class, () -> notificationService.getPaginatedSummary(0, size));
    }

    @Test
    void should_throw_invalid_value_when_page_is_negative() {
        lenient().when(authService.getAuthenticatedUser()).thenReturn(mockUser);
        assertThrows(InvalidValueException.class, () -> notificationService.getPaginatedSummary(-1, 20));
    }

    @Test
    void should_limit_page_size_to_100_when_size_is_500() {
        assertEquals(100, requestedPageable(0, 500).getPageSize());
    }

    @Test
    void should_keep_page_size_100_when_size_is_100() {
        assertEquals(100, requestedPageable(0, 100).getPageSize());
    }

    @Test
    void should_accept_page_size_1_when_size_is_1() {
        assertEquals(1, requestedPageable(2, 1).getPageSize());
    }
}