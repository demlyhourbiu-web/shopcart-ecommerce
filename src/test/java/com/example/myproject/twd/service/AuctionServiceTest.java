package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.Bid;
import com.example.myproject.twd.repository.AuctionRepository;
import com.example.myproject.twd.repository.AuctionWinnerRepository;
import com.example.myproject.twd.repository.BidRepository;
import com.example.myproject.twd.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuctionServiceTest {

    @Mock
    private AuctionRepository auctionRepository;

    @Mock
    private BidRepository bidRepository;

    @Mock
    private AuctionWinnerRepository winnerRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private AuctionService auctionService;

    @Test
    void acceptsHigherBidAndUpdatesCurrentPriceUnderAuctionLock() {
        Auction auction = auction();
        when(auctionRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(auction));
        when(bidRepository.save(any(Bid.class))).thenAnswer(invocation -> {
            Bid bid = invocation.getArgument(0);
            bid.setId(8L);
            return bid;
        });

        Bid bid = auctionService.placeBid(4L, 12L, new BigDecimal("15.00"));

        assertEquals(8L, bid.getId());
        assertEquals(new BigDecimal("15.00"), auction.getCurrentPrice());
        verify(auctionRepository).save(auction);
    }

    @Test
    void rejectsBidThatDoesNotExceedCurrentPrice() {
        when(auctionRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(auction()));

        assertThrows(ResponseStatusException.class,
                () -> auctionService.placeBid(4L, 12L, new BigDecimal("10.00")));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    @Test
    void preventsSellerFromBiddingOnTheirOwnAuction() {
        when(auctionRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(auction()));

        assertThrows(ResponseStatusException.class,
                () -> auctionService.placeBid(4L, 11L, new BigDecimal("15.00")));

        verify(bidRepository, never()).save(any(Bid.class));
    }

    private Auction auction() {
        Auction auction = new Auction();
        auction.setId(4L);
        auction.setSellerUserId(11L);
        auction.setStartingPrice(new BigDecimal("10.00"));
        auction.setCurrentPrice(new BigDecimal("10.00"));
        auction.setStartsAt(LocalDateTime.now().minusMinutes(1));
        auction.setEndsAt(LocalDateTime.now().plusMinutes(10));
        auction.setStatus("ACTIVE");
        return auction;
    }
}
