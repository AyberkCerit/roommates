package com.roommates.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

class UserDeleteIT extends AbstractIT {
    @Test
    void deleteUserWhoIsOnlyMember_removesMembershipAndKeepsRoom() {
        TestUser sahip = users.create();
        TestUser uye = users.create();
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 4);
        rooms.addMember(oda, uye, RoomRole.MEMBER);

        assertThat(mvc.delete().uri("/api/users/" + uye.id())
                .header(HttpHeaders.AUTHORIZATION, users.admin().bearer()))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.get().uri("/api/rooms/" + oda).header(HttpHeaders.AUTHORIZATION, sahip.bearer()))
                .hasStatus(HttpStatus.OK)
                .bodyJson().extractingPath("$.memberCount").isEqualTo(1);
    }
}
