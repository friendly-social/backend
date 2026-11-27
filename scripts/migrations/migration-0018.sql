CREATE TABLE community_post_entities (
    rich_id BIGINT NOT NULL,
    post_id BIGINT NOT NULL,
    type varchar(32) NOT NULL,
    mention_user_id BIGINT,
    PRIMARY KEY (post_id, rich_id)
);

ALTER TABLE community_posts
    RENAME plain_text TO plain_markdown;
