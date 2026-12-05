CREATE TABLE community_post_visibility (
    post_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    reference_counter BIGINT NOT NULL,
    PRIMARY KEY (post_id, user_id)
);

ALTER TABLE community_posts
    ADD private BOOL;
UPDATE community_posts SET private = false;
ALTER TABLE community_posts
    ALTER private SET NOT NULL;
