-- P4.2 account login (username/password)
ALTER TABLE `user`
    ADD COLUMN `username` VARCHAR(50) NULL AFTER `id`,
    ADD COLUMN `password` VARCHAR(64) NULL AFTER `username`;

ALTER TABLE `user`
    ADD UNIQUE KEY `uk_user_username` (`username`);

-- demo account for local H5: demo / 123456
UPDATE `user`
SET `username` = 'demo',
    `password` = SHA2('123456', 256)
WHERE `id` = 5;
