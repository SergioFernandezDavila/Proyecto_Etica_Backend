package com.inmobiliaria.identity_service.service;

import com.inmobiliaria.identity_service.domain.DatabaseSequence;
import com.inmobiliaria.identity_service.domain.UserType;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SequenceGeneratorService {

  private final MongoOperations mongoOperations;

  public String generateUserId(UserType userType, boolean isOsi) {
    String prefix =
        isOsi
            ? "OSI"
            : switch (userType) {
              case ADMIN -> "ADM";
              case EMPLOYEE -> "EMP";
              case OWNER -> "OWN";
              case INTERESTED_CLIENT -> "CLI";
            };

    String seqKey = "user_seq_" + prefix;
    DatabaseSequence counter =
        mongoOperations.findAndModify(
            Query.query(Criteria.where("_id").is(seqKey)),
            new Update().inc("seq", 1),
            FindAndModifyOptions.options().returnNew(true).upsert(true),
            DatabaseSequence.class);

    long number = !Objects.isNull(counter) ? counter.getSeq() : 1L;
    return String.format("USR-%s-%04d", prefix, number);
  }
}
