package com.example.myproject.twd.service;

import com.example.myproject.twd.entity.Auction;
import com.example.myproject.twd.entity.AuctionWinner;
import com.example.myproject.twd.entity.Bid;
import com.example.myproject.twd.entity.Product;
import com.example.myproject.twd.repository.AuctionRepository;
import com.example.myproject.twd.repository.AuctionWinnerRepository;
import com.example.myproject.twd.repository.BidRepository;
import com.example.myproject.twd.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class AuctionService {

    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final AuctionWinnerRepository winnerRepository;
    private final ProductRepository productRepository;

    @Autowired(required = false)
    private AuctionRealtimeService auctionRealtimeService;

    public AuctionService(
            AuctionRepository auctionRepository,
            BidRepository bidRepository,
            AuctionWinnerRepository winnerRepository,
            ProductRepository productRepository) {
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.winnerRepository = winnerRepository;
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public List<Auction> getAuctions() {
        return auctionRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Auction getAuction(Long id) {
        return findAuction(id);
    }

    @Transactional
    public Auction createAuction(Long sellerUserId, Long productId, BigDecimal startingPrice,
            LocalDateTime startsAt, LocalDateTime endsAt) {
        validateAuctionInput(productId, startingPrice, startsAt, endsAt);
        Auction auction = new Auction();
        auction.setProductId(productId);
        auction.setSellerUserId(sellerUserId);
        auction.setStartingPrice(startingPrice);
        auction.setCurrentPrice(startingPrice);
        auction.setStartsAt(startsAt);
        auction.setEndsAt(endsAt);
        auction.setStatus(startsAt.isAfter(LocalDateTime.now()) ? "SCHEDULED" : "ACTIVE");
        return auctionRepository.save(auction);
    }

    @Transactional
    public Auction updateAuction(Long id, Long productId, BigDecimal startingPrice,
            LocalDateTime startsAt, LocalDateTime endsAt) {
        Auction auction = auctionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found"));
        if (!"SCHEDULED".equals(auction.getStatus())
                || !bidRepository.findByAuctionIdOrderByAmountDescCreatedAtAsc(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an unbid scheduled auction can be edited");
        }
        validateAuctionInput(productId, startingPrice, startsAt, endsAt);
        auction.setProductId(productId);
        auction.setStartingPrice(startingPrice);
        auction.setCurrentPrice(startingPrice);
        auction.setStartsAt(startsAt);
        auction.setEndsAt(endsAt);
        return auctionRepository.save(auction);
    }

    @Transactional
    public void deleteAuction(Long id) {
        Auction auction = findAuction(id);
        if (!"SCHEDULED".equals(auction.getStatus())
                || !bidRepository.findByAuctionIdOrderByAmountDescCreatedAtAsc(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an unbid scheduled auction can be deleted");
        }
        auctionRepository.delete(auction);
    }

    @Transactional
    public Bid placeBid(Long auctionId, Long userId, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bid amount must be positive");
        }
        Auction auction = auctionRepository.findByIdForUpdate(auctionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found"));
        LocalDateTime now = LocalDateTime.now();
        if (!now.isBefore(auction.getEndsAt()) || now.isBefore(auction.getStartsAt())
                || "ENDED".equals(auction.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Auction is not open for bidding");
        }
        if (auction.getSellerUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Auction sellers cannot bid on their own item");
        }
        if (amount.compareTo(auction.getCurrentPrice()) <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bid must exceed the current price");
        }
        Bid bid = new Bid();
        bid.setAuctionId(auctionId);
        bid.setUserId(userId);
        bid.setAmount(amount);
        Bid savedBid = bidRepository.save(bid);
        auction.setCurrentPrice(amount);
        auction.setStatus("ACTIVE");
        auctionRepository.save(auction);
        notifyRealtimeAfterCommit(auctionId);
        return savedBid;
    }

    @Transactional
    public Auction publishAuction(Long id) {
        Auction auction = auctionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found"));
        LocalDateTime now = LocalDateTime.now();
        if ("ENDED".equals(auction.getStatus()) || !auction.getEndsAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ended auctions cannot be published");
        }
        if (auction.getStartsAt().isAfter(now)) {
            auction.setStartsAt(now);
        }
        auction.setStatus("ACTIVE");
        Auction saved = auctionRepository.save(auction);
        notifyRealtimeAfterCommit(id);
        return saved;
    }

    @Transactional
    public Optional<AuctionWinner> closeAuctionManually(Long id) {
        Auction auction = auctionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found"));
        if ("ENDED".equals(auction.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Auction is already closed and cannot be closed again");
        }
        LocalDateTime now = LocalDateTime.now();
        if (!now.isBefore(auction.getEndsAt())) {
            closeAuction(id);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Auction closing time has already passed and it has closed automatically");
        }
        return closeAuction(id);
    }

    @Transactional
    public Optional<AuctionWinner> closeAuction(Long id) {
        Auction auction = auctionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found"));
        if ("ENDED".equals(auction.getStatus())) {
            return winnerRepository.findByAuctionId(id);
        }
        auction.setStatus("ENDED");
        auctionRepository.save(auction);
        Optional<AuctionWinner> existingWinner = winnerRepository.findByAuctionId(id);
        if (existingWinner.isPresent()) {
            return existingWinner;
        }
        Optional<Bid> highestBid = bidRepository.findFirstByAuctionIdOrderByAmountDescCreatedAtAsc(id);
        if (highestBid.isEmpty()) {
            notifyRealtimeAfterCommit(id);
            return Optional.empty();
        }

        Bid winningBid = highestBid.get();
        AuctionWinner winner = new AuctionWinner();
        winner.setAuctionId(id);
        winner.setBidId(winningBid.getId());
        winner.setUserId(winningBid.getUserId());
        winner.setAmount(winningBid.getAmount());
        AuctionWinner savedWinner = winnerRepository.save(winner);
        notifyRealtimeAfterCommit(id);
        return Optional.of(savedWinner);
    }

    @Scheduled(fixedDelay = 1_000)
    @Transactional
    public void closeExpiredAuctions() {
        LocalDateTime now = LocalDateTime.now();
        auctionRepository.findByStatusInAndEndsAtLessThanEqual(List.of("SCHEDULED", "ACTIVE"), now)
                .forEach(auction -> closeAuction(auction.getId()));
        auctionRepository.findByStatusAndStartsAtLessThanEqual("SCHEDULED", now)
                .forEach(auction -> {
                    auctionRepository.findByIdForUpdate(auction.getId())
                            .filter(current -> "SCHEDULED".equals(current.getStatus())
                                    && !current.getStartsAt().isAfter(now)
                                    && current.getEndsAt().isAfter(now))
                            .ifPresent(current -> {
                                current.setStatus("ACTIVE");
                                auctionRepository.save(current);
                                notifyRealtimeAfterCommit(current.getId());
                            });
                });
    }

    @Transactional(readOnly = true)
    public List<Bid> getBids(Long auctionId) {
        if (!auctionRepository.existsById(auctionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found");
        }
        return bidRepository.findByAuctionIdOrderByAmountDescCreatedAtAsc(auctionId);
    }

    @Transactional(readOnly = true)
    public List<AuctionWinner> getWinners() {
        return winnerRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Optional<AuctionWinner> getWinner(Long auctionId) {
        if (!auctionRepository.existsById(auctionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found");
        }
        return winnerRepository.findByAuctionId(auctionId);
    }

    private Auction findAuction(Long id) {
        return auctionRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Auction not found"));
    }

    private void validateAuctionInput(
            Long productId, BigDecimal startingPrice, LocalDateTime startsAt, LocalDateTime endsAt) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product not found"));
        if (Boolean.FALSE.equals(product.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Inactive products cannot be auctioned");
        }
        if (startingPrice == null || startingPrice.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Starting price must be positive");
        }
        if (startsAt == null || endsAt == null || !endsAt.isAfter(startsAt)
                || !endsAt.isAfter(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Auction end time must be after its start time and now");
        }
    }

    private void notifyRealtimeAfterCommit(Long auctionId) {
        if (auctionRealtimeService == null || auctionId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    auctionRealtimeService.broadcastAuctionUpdate(auctionId);
                }
            });
        } else {
            auctionRealtimeService.broadcastAuctionUpdate(auctionId);
        }
    }
}
